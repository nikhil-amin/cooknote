import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson, postJson, postMultipart, putMultipart } from '../../api/client';
import {
  deleteEntry,
  fieldKey,
  getSubmissionSettings,
  isOpen,
  submit,
  toSubmissionFailure,
  updateEntry,
} from './submissionsApi';
import { ENTRY, okResult, problem, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return {
    ...actual,
    getJson: vi.fn(),
    postJson: vi.fn(),
    postMultipart: vi.fn(),
    putMultipart: vi.fn(),
    deleteJson: vi.fn(),
  };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);
const mockedMultipart = vi.mocked(postMultipart);
const mockedPut = vi.mocked(putMultipart);
const mockedDelete = vi.mocked(deleteJson);

afterEach(() => {
  vi.resetAllMocks();
});

async function partJson(form: FormData | undefined, name: string): Promise<unknown> {
  const part = form?.get(name) as Blob;
  expect(part.type).toBe('application/json');
  return JSON.parse(await part.text());
}

describe('fieldKey', () => {
  it.each([
    ['title', 'title'],
    ['ingredients', 'ingredients'],
    ['ingredients[2].name', 'ingredients-2-name'],
    ['ingredients[10].unit', 'ingredients-10-unit'],
    ['steps[0]', 'steps-0'],
    ['cookMinutes', 'cookMinutes'],
  ])('maps %s to %s', (path, key) => {
    expect(fieldKey(path)).toBe(key);
  });
});

describe('toSubmissionFailure', () => {
  it('puts each path error on its row field, first message per field', () => {
    const failure = toSubmissionFailure(
      problem(400, 'VALIDATION_FAILED', {
        errors: [
          { field: 'ingredients[1].name', code: 'REQUIRED', message: 'Enter the ingredient name.' },
          { field: 'steps[0]', code: 'TOO_LONG', message: 'Use 2,000 characters or fewer.' },
          { field: 'steps[0]', code: 'REQUIRED', message: 'second' },
          { field: 'title', code: 'TOO_LONG', message: 'Too long.' },
        ],
      }),
    );

    expect(failure.code).toBe('VALIDATION_FAILED');
    expect(failure.fieldErrors).toEqual({
      'ingredients-1-name': 'Enter the ingredient name.',
      'steps-0': 'Use 2,000 characters or fewer.',
      title: 'Too long.',
    });
    expect(failure.transient).toBe(false);
  });

  it('keeps retryAfterSeconds of RETRY_NOT_YET_AVAILABLE', () => {
    const failure = toSubmissionFailure(
      problem(429, 'RETRY_NOT_YET_AVAILABLE', { retryAfterSeconds: 38 }),
    );
    expect(failure.retryAfterSeconds).toBe(38);
    expect(failure.message).toBe('Detail of RETRY_NOT_YET_AVAILABLE.');
  });

  it('keeps recipeId of SUBMISSION_ALREADY_SAVED and status of a lock', () => {
    expect(
      toSubmissionFailure(problem(409, 'SUBMISSION_ALREADY_SAVED', { recipeId: 'r-1' })).recipeId,
    ).toBe('r-1');
    expect(
      toSubmissionFailure(problem(409, 'SUBMISSION_LOCKED', { currentStatus: 'PROCESSING' }))
        .currentStatus,
    ).toBe('PROCESSING');
  });

  it('treats an unreachable server as transient', () => {
    const failure = toSubmissionFailure({ kind: 'unreachable' });
    expect(failure.transient).toBe(true);
    expect(failure.message).toMatch(/can’t reach its server/);
  });
});

describe('isOpen', () => {
  it('is true only while analysis is pending or running', () => {
    expect(isOpen('PENDING_ANALYSIS')).toBe(true);
    expect(isOpen('PROCESSING')).toBe(true);
    expect(isOpen('FAILED')).toBe(false);
    expect(isOpen('SAVED')).toBe(false);
  });
});

describe('submit', () => {
  it('sends JSON without a photo', async () => {
    mockedPost.mockResolvedValue(okResult(submission(), 201));

    const outcome = await submit(ENTRY);

    expect(outcome.ok).toBe(true);
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/submissions', ENTRY);
    expect(mockedMultipart).not.toHaveBeenCalled();
  });

  it('sends an entry JSON part and a photo part with a photo', async () => {
    mockedMultipart.mockResolvedValue(okResult(submission(), 201));
    const photo = new File(['x'], 'dish.png', { type: 'image/png' });

    await submit(ENTRY, photo);

    const form = mockedMultipart.mock.calls[0]?.[1];
    expect(mockedMultipart.mock.calls[0]?.[0]).toBe('/api/v1/submissions');
    expect(form?.get('photo')).toBe(photo);
    expect(await partJson(form, 'entry')).toEqual(ENTRY);
  });
});

describe('updateEntry', () => {
  it('puts the entry, its version and the photo decision as multipart', async () => {
    mockedPut.mockResolvedValue(okResult(submission({ version: 3 })));
    const update = { ...ENTRY, version: 2, removePhoto: true };

    const outcome = await updateEntry('s-1', update);

    expect(outcome.ok).toBe(true);
    const form = mockedPut.mock.calls[0]?.[1];
    expect(mockedPut.mock.calls[0]?.[0]).toBe('/api/v1/submissions/s-1');
    expect(form?.has('photo')).toBe(false);
    expect(await partJson(form, 'entry')).toEqual(update);
  });
});

describe('deleteEntry', () => {
  it('succeeds on 204', async () => {
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });

    expect(await deleteEntry('s-1')).toEqual({ ok: true, value: null });
    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/submissions/s-1');
  });

  it('reports a conflict code', async () => {
    mockedDelete.mockResolvedValue(problem(409, 'SUBMISSION_LOCKED'));

    const outcome = await deleteEntry('s-1');

    expect(outcome.ok ? undefined : outcome.failure.code).toBe('SUBMISSION_LOCKED');
  });
});

// 012: the form's settings, and the two new refusals of Retry.
describe('getSubmissionSettings', () => {
  it('reads the settings', async () => {
    const value = {
      maxEntryCharacters: 12_000,
      aiConfigured: true,
      aiProvider: 'Anthropic',
      aiLocal: false,
    };
    mockedGet.mockResolvedValue(okResult(value));

    expect(await getSubmissionSettings()).toEqual({ ok: true, value });
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/submissions/settings');
  });

  it('refuses an answer without them', async () => {
    mockedGet.mockResolvedValue(okResult(submission()));

    expect((await getSubmissionSettings()).ok).toBe(false);
  });
});

describe('the refusals of a limit', () => {
  it.each([
    [429, 'DAILY_ANALYSIS_LIMIT_REACHED'],
    [503, 'ANALYSIS_PAUSED'],
    [503, 'ANALYSIS_NOT_CONFIGURED'],
  ] as const)('keeps the code of a %s %s', (status, code) => {
    expect(toSubmissionFailure(problem(status, code)).code).toBe(code);
  });
});
