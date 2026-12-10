import { describe, expect, it } from 'vitest';
import type { ApiResult } from '../../api/client';
import { fieldKey, isOpen, toSubmissionFailure } from './submissionsApi';

function problem(
  status: number,
  code: string,
  extra: Record<string, unknown> = {},
): ApiResult<never> {
  return {
    kind: 'response',
    ok: false,
    status,
    body: {
      type: 'about:blank',
      title: 'Problem',
      status,
      detail: 'Detail from the server.',
      instance: '/api/v1/submissions',
      code,
      ...extra,
    },
  };
}

describe('fieldKey', () => {
  it.each([
    ['name', 'name'],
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
          { field: 'text', code: 'TEXT_TOO_LONG', message: 'Too long.' },
        ],
      }),
    );

    expect(failure.code).toBe('VALIDATION_FAILED');
    expect(failure.fieldErrors).toEqual({
      'ingredients-1-name': 'Enter the ingredient name.',
      'steps-0': 'Use 2,000 characters or fewer.',
      text: 'Too long.',
    });
    expect(failure.transient).toBe(false);
  });

  it('keeps retryAfterSeconds of RETRY_NOT_YET_AVAILABLE', () => {
    const failure = toSubmissionFailure(
      problem(429, 'RETRY_NOT_YET_AVAILABLE', { retryAfterSeconds: 38 }),
    );
    expect(failure.retryAfterSeconds).toBe(38);
    expect(failure.message).toBe('Detail from the server.');
  });

  it('keeps recipeId of SUBMISSION_ALREADY_SAVED and status of a conflict', () => {
    expect(
      toSubmissionFailure(problem(409, 'SUBMISSION_ALREADY_SAVED', { recipeId: 'r-1' })).recipeId,
    ).toBe('r-1');
    expect(
      toSubmissionFailure(problem(409, 'SUBMISSION_STATUS_CONFLICT', { currentStatus: 'FAILED' }))
        .currentStatus,
    ).toBe('FAILED');
  });

  it.each(['SUBMISSION_NOT_FOUND', 'RETRY_LIMIT_REACHED'])('uses the detail of %s', (code) => {
    const failure = toSubmissionFailure(problem(code === 'SUBMISSION_NOT_FOUND' ? 404 : 409, code));
    expect(failure.code).toBe(code);
    expect(failure.message).toBe('Detail from the server.');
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
    expect(isOpen('ANALYSIS_READY')).toBe(false);
    expect(isOpen('SAVED')).toBe(false);
  });
});
