import { cleanup, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson, putMultipart } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { CONFLICT_MESSAGE, InReviewPage, SAVED_MESSAGE, STATUS_TEXT } from './InReviewPage';
import { ENTRY, failed, ID, okResult, problem, processing, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn(), putMultipart: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);
const mockedPut = vi.mocked(putMultipart);

function show() {
  renderRoute(<InReviewPage />, { path: '/in-review/:id', url: `/in-review/${ID}` });
}

const button = (name: string) => screen.queryByRole('button', { name });
const saveButton = () => screen.findByRole('button', { name: 'Save changes' });

describe('InReviewPage', () => {
  afterEach(() => {
    // Unmount first: a form that mounts late would otherwise ask a reset mock for its settings.
    cleanup();
    vi.useRealTimers();
    mockedGet.mockReset();
    mockedPost.mockReset();
    mockedPut.mockReset();
  });

  it('shows a waiting entry prefilled and editable, with Delete but no Retry', async () => {
    mockedGet.mockResolvedValue(okResult(submission()));

    show();

    expect(await screen.findByText(STATUS_TEXT.waiting)).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: ENTRY.title })).toBeInTheDocument();
    expect(screen.getByLabelText('Ingredients')).toHaveValue(ENTRY.ingredients);
    expect(screen.getByLabelText('Method')).toHaveValue(ENTRY.method);
    expect(button('Save changes')).toBeInTheDocument();
    expect(button('Delete')).toBeInTheDocument();
    expect(button('Retry')).not.toBeInTheDocument();
  });

  it('is read-only while the AI is reviewing', async () => {
    mockedGet.mockResolvedValue(okResult(processing()));

    show();

    expect(await screen.findByText(STATUS_TEXT.reviewing)).toBeInTheDocument();
    expect(screen.getByLabelText('Method')).toHaveAttribute('readonly');
    expect(button('Save changes')).not.toBeInTheDocument();
    expect(button('Delete')).not.toBeInTheDocument();
  });

  it('offers Retry and the retries used for a failed entry', async () => {
    mockedGet.mockResolvedValue(okResult(failed({ allowed: true, availableInSeconds: 0 })));
    mockedPost.mockResolvedValue(okResult(submission(), 202));
    const user = userEvent.setup();
    show();

    expect(await screen.findByText(new RegExp(STATUS_TEXT.failed))).toBeInTheDocument();
    expect(screen.getByText('Retries used: 0 of 5')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Retry' }));

    expect(mockedPost).toHaveBeenCalledWith(`/api/v1/submissions/${ID}/retry`);
    expect(await screen.findByText(STATUS_TEXT.waiting)).toBeInTheDocument();
  });

  it('offers only Delete at the retry limit', async () => {
    mockedGet.mockResolvedValue(okResult(failed({ availableInSeconds: null, retriesUsed: 5 })));

    show();

    expect(await screen.findByText(STATUS_TEXT.limit)).toBeInTheDocument();
    expect(button('Retry')).not.toBeInTheDocument();
    expect(button('Save changes')).not.toBeInTheDocument();
    expect(button('Delete')).toBeInTheDocument();
  });

  it('saves a change with the loaded version and says so', async () => {
    mockedGet.mockResolvedValue(okResult(submission({ version: 3 })));
    mockedPut.mockResolvedValue(okResult(submission({ title: 'Paneer tikka', version: 4 })));
    const user = userEvent.setup();
    show();

    await user.clear(await screen.findByLabelText('Title'));
    await user.type(screen.getByLabelText('Title'), 'Paneer tikka');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText(SAVED_MESSAGE)).toBeInTheDocument();
    expect(mockedPut).toHaveBeenCalledTimes(1);
    const [url, form] = mockedPut.mock.calls[0] as [string, FormData];
    expect(url).toBe(`/api/v1/submissions/${ID}`);
    const sent = JSON.parse(await (form.get('entry') as Blob).text()) as unknown;
    expect(sent).toMatchObject({ title: 'Paneer tikka', version: 3, removePhoto: false });
  });

  it('keeps the typing after a version conflict until Reload', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(submission()))
      .mockResolvedValue(okResult(submission({ title: 'Changed elsewhere', version: 2 })));
    mockedPut.mockResolvedValue(problem(409, 'SUBMISSION_VERSION_CONFLICT'));
    const user = userEvent.setup();
    show();

    await user.type(await screen.findByLabelText('Title'), ' mine');
    await user.click(await saveButton());

    expect(await screen.findByText(CONFLICT_MESSAGE)).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue(`${ENTRY.title} mine`);

    await user.click(screen.getByRole('button', { name: 'Reload' }));

    expect(await screen.findByDisplayValue('Changed elsewhere')).toBeInTheDocument();
    expect(screen.queryByText(CONFLICT_MESSAGE)).not.toBeInTheDocument();
  });

  it('says that unsaved typing was not kept when the review has started', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(submission()))
      .mockResolvedValue(okResult(processing()));
    const user = userEvent.setup();
    show();

    await user.type(await screen.findByLabelText('Title'), ' mine');

    expect(
      await screen.findByText(
        `${STATUS_TEXT.reviewing} ${STATUS_TEXT.lost}`,
        {},
        { timeout: 3000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue(ENTRY.title);
  });

  it('opens the existing recipe when a save finds it already saved', async () => {
    mockedGet.mockResolvedValue(okResult(submission()));
    mockedPut.mockResolvedValue(problem(409, 'SUBMISSION_ALREADY_SAVED', { recipeId: 'recipe-1' }));
    const user = userEvent.setup();
    show();

    await user.click(await saveButton());

    expect(await screen.findByTestId('location')).toHaveTextContent('/recipes/recipe-1');
  });

  it('turns read-only when a save finds the entry being reviewed', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(submission()))
      .mockResolvedValue(okResult(processing()));
    mockedPut.mockResolvedValue(problem(409, 'SUBMISSION_LOCKED'));
    const user = userEvent.setup();
    show();

    await user.click(await saveButton());

    expect(await screen.findByText(STATUS_TEXT.reviewing, { exact: false })).toBeInTheDocument();
    expect(screen.getByLabelText('Method')).toHaveAttribute('readonly');
  });

  it.each(['SUBMISSION_STATUS_CONFLICT', 'RETRY_LIMIT_REACHED'])(
    'reads the entry again when a retry is refused with %s',
    async (code) => {
      mockedGet
        .mockResolvedValueOnce(okResult(failed({ allowed: true, availableInSeconds: 0 })))
        .mockResolvedValue(okResult(failed({ availableInSeconds: null, retriesUsed: 5 })));
      mockedPost.mockResolvedValue(problem(409, code));
      const user = userEvent.setup();
      show();

      await user.click(await screen.findByRole('button', { name: 'Retry' }));

      expect(await screen.findByText(STATUS_TEXT.limit)).toBeInTheDocument();
    },
  );

  it('says when the analyser was unavailable', async () => {
    mockedGet.mockResolvedValue(okResult(failed({}, 'ANALYSER_UNAVAILABLE')));

    show();

    expect(await screen.findByText(new RegExp(STATUS_TEXT.unavailable))).toBeInTheDocument();
  });

  it('opens the recipe once the entry is saved', async () => {
    mockedGet.mockResolvedValue(
      okResult(submission({ status: 'SAVED', editable: false, recipeId: 'recipe-1' })),
    );

    show();

    expect(await screen.findByTestId('location')).toHaveTextContent('/recipes/recipe-1');
  });

  it('says when the entry is not there', async () => {
    mockedGet.mockResolvedValue(problem(404, 'SUBMISSION_NOT_FOUND'));

    show();

    expect(await screen.findByText('This recipe could not be found.')).toBeInTheDocument();
  });

  // 012 (US3, US4): the notice, and why a retry is blocked.
  it('shows the notice naming the provider', async () => {
    mockedGet.mockImplementation((url) =>
      Promise.resolve(
        url.endsWith('/settings')
          ? okResult({
              maxEntryCharacters: 12_000,
              aiConfigured: true,
              aiProvider: 'Groq',
              aiLocal: false,
            })
          : okResult(submission()),
      ),
    );

    show();

    expect(await screen.findByText(/are sent to Groq/)).toBeInTheDocument();
  });

  // 014 (FR-005, FR-009): nothing analyses until a provider is configured.
  const NOT_SET_UP_STATUS =
    'AI analysis is not set up yet. You can still change or delete this recipe; it will be' +
    ' analysed once AI is set up.';
  const notSetUp = () => failed({ availableInSeconds: null, blockedBy: 'NOT_CONFIGURED' });
  /** `failed` locks an entry with no wait time; being not set up does not. */
  const unlocked = () => ({ ...notSetUp(), editable: true, lockReason: null });

  it('says analysis is not set up and offers no Retry', async () => {
    mockedGet.mockResolvedValue(okResult(unlocked()));

    show();

    expect(await screen.findByText(NOT_SET_UP_STATUS)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();
    expect(button('Save changes')).toBeEnabled();
    expect(screen.queryByText(/You can retry in/)).not.toBeInTheDocument();
  });

  it('shows the message and reloads when Retry is answered not set up', async () => {
    let reads = 0;
    mockedGet.mockImplementation((url) => {
      if (url.endsWith('/settings')) {
        return Promise.resolve(
          okResult({
            maxEntryCharacters: 12_000,
            aiConfigured: false,
            aiProvider: null,
            aiLocal: false,
          }),
        );
      }
      reads += 1;
      return Promise.resolve(
        okResult(reads === 1 ? failed({ allowed: true, availableInSeconds: 0 }) : unlocked()),
      );
    });
    mockedPost.mockResolvedValue(problem(503, 'ANALYSIS_NOT_CONFIGURED'));

    show();
    await userEvent.click(await screen.findByRole('button', { name: 'Retry' }));

    expect(await screen.findByText(NOT_SET_UP_STATUS)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();
    expect(reads).toBe(2);
  });

  it('says the daily limit is reached and when to retry, with Retry disabled', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date(2026, 11, 14, 13, 0, 0) });
    mockedGet.mockResolvedValue(
      okResult(
        failed({ availableInSeconds: 5400, blockedBy: 'DAILY_LIMIT' }, 'DAILY_LIMIT_REACHED'),
      ),
    );

    show();

    expect(
      await screen.findByText('Daily analysis limit reached. You can retry after 14:30.'),
    ).toBeInTheDocument();
    expect(button('Retry')).toBeDisabled();
    expect(screen.queryByText(/You can retry in/)).not.toBeInTheDocument();
    vi.useRealTimers();
  });

  it('says it can be retried now once the daily window has passed', async () => {
    mockedGet.mockResolvedValue(
      okResult(failed({ allowed: true, availableInSeconds: 0 }, 'DAILY_LIMIT_REACHED')),
    );

    show();

    expect(
      await screen.findByText('Daily analysis limit reached. You can retry now.'),
    ).toBeInTheDocument();
    expect(button('Retry')).toBeEnabled();
  });

  it.each(['ANALYSER_UNAVAILABLE', 'ANALYSIS_FAILED'] as const)(
    'says AI review is paused while the budget is used up (%s)',
    async (kind) => {
      vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-12-14T12:00:00Z') });
      const toNewYear = (Date.parse('2027-01-01T00:00:00Z') - Date.now()) / 1000;
      mockedGet.mockResolvedValue(
        okResult(failed({ availableInSeconds: toNewYear, blockedBy: 'BUDGET' }, kind)),
      );

      show();

      expect(
        await screen.findByText(
          'AI review is paused until 1 January. It may resume sooner if the budget is raised.' +
            ' Your recipe is saved.',
        ),
      ).toBeInTheDocument();
      expect(button('Retry')).toBeDisabled();
      expect(screen.queryByText(/You can retry in/)).not.toBeInTheDocument();
      vi.useRealTimers();
    },
  );

  it.each([
    [429, 'DAILY_ANALYSIS_LIMIT_REACHED', 'DAILY_LIMIT', /Daily analysis limit reached/],
    [503, 'ANALYSIS_PAUSED', 'BUDGET', /AI review is paused until/],
  ] as const)(
    're-reads the entry after a %s refusal of Retry',
    async (status, code, blockedBy, message) => {
      let reads = 0;
      mockedGet.mockImplementation((url) => {
        if (url.endsWith('/settings')) {
          return Promise.resolve(
            okResult({
              maxEntryCharacters: 12_000,
              aiConfigured: true,
              aiProvider: null,
              aiLocal: false,
            }),
          );
        }
        reads += 1;
        return Promise.resolve(
          okResult(
            reads === 1
              ? failed({ allowed: true, availableInSeconds: 0 })
              : failed({ availableInSeconds: 3600, blockedBy }),
          ),
        );
      });
      mockedPost.mockResolvedValue(problem(status, code));
      const user = userEvent.setup();
      show();

      await user.click(await screen.findByRole('button', { name: 'Retry' }));

      expect(await screen.findByText(message)).toBeInTheDocument();
      expect(button('Retry')).toBeDisabled();
    },
  );
});
