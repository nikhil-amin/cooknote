import type { ApiResult } from '../../api/client';
import type { Submission, SubmissionPage, SubmissionSummary } from './submissionsApi';

export const ID = '6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c';

export const ENTRY = {
  title: 'Paneer curry',
  ingredients: 'two onions\n200 g paneer\na little salt',
  method: 'Chop the onions. Fry the paneer for 20 minutes.',
};

export function submission(overrides: Partial<Submission> = {}): Submission {
  return {
    id: ID,
    status: 'PENDING_ANALYSIS',
    ...ENTRY,
    version: 0,
    photo: null,
    submittedAt: '2026-12-10T09:15:02Z',
    statusChangedAt: '2026-12-10T09:15:02Z',
    editable: true,
    lockReason: null,
    failure: null,
    retry: null,
    recipeId: null,
    ...overrides,
  };
}

export function processing(overrides: Partial<Submission> = {}): Submission {
  return submission({
    status: 'PROCESSING',
    editable: false,
    lockReason: 'ANALYSING',
    ...overrides,
  });
}

/** What the server says blocks a retry, when a test does not say. */
function blockedByDefault(retry: Partial<NonNullable<Submission['retry']>>) {
  if (retry.availableInSeconds === null) {
    return 'RETRY_LIMIT';
  }
  return retry.allowed === true ? null : 'COOLDOWN';
}

export function failed(
  retry: Partial<NonNullable<Submission['retry']>> = {},
  kind: NonNullable<Submission['failure']>['kind'] = 'ANALYSIS_FAILED',
): Submission {
  const atLimit = retry.availableInSeconds === null;
  return submission({
    status: 'FAILED',
    statusChangedAt: '2026-12-10T09:15:04Z',
    editable: !atLimit,
    lockReason: atLimit ? 'RETRY_LIMIT_REACHED' : null,
    failure: { kind },
    retry: {
      allowed: false,
      availableInSeconds: 3,
      blockedBy: blockedByDefault(retry),
      retriesUsed: 0,
      maxRetries: 5,
      ...retry,
    },
  });
}

export function entry(overrides: Partial<SubmissionSummary> = {}): SubmissionSummary {
  return {
    id: ID,
    status: 'PENDING_ANALYSIS',
    title: ENTRY.title,
    photo: null,
    submittedAt: '2026-12-10T09:15:02Z',
    ...overrides,
  };
}

export function entries(
  items: SubmissionSummary[] = [],
  hasMore = false,
  page = 0,
): SubmissionPage {
  return { items, page, size: 20, hasMore };
}

export function okResult<T>(body: T, status = 200): ApiResult<T> {
  return { kind: 'response', ok: true, status, body };
}

export function problem(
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
      detail: `Detail of ${code}.`,
      instance: '/api/v1/submissions',
      code,
      ...extra,
    },
  };
}
