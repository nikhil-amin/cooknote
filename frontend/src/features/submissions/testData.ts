import type { ApiResult } from '../../api/client';
import type { Draft, Submission } from './submissionsApi';

export const ID = '6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c';

export const TEXT = 'Paneer curry\nI take two onions and 200 g paneer. Fry for 20 minutes.';

export const DRAFT: Draft = {
  name: 'Paneer curry',
  classification: 'VEG',
  ingredients: [
    { name: 'onions', quantity: 'two', unit: null },
    { name: 'paneer', quantity: '200', unit: 'g' },
    { name: 'salt', quantity: null, unit: null },
  ],
  steps: ['Chop the onions.', 'Fry the paneer.'],
  prepMinutes: null,
  cookMinutes: 20,
  servings: null,
  notes: ['Quantity of salt not given.'],
};

export function submission(overrides: Partial<Submission> = {}): Submission {
  return {
    id: ID,
    status: 'PENDING_ANALYSIS',
    originalText: TEXT,
    submittedAt: '2026-12-10T09:15:02Z',
    statusChangedAt: '2026-12-10T09:15:02Z',
    failure: null,
    retry: null,
    draft: null,
    recipeId: null,
    ...overrides,
  };
}

export function ready(): Submission {
  return submission({ status: 'ANALYSIS_READY', draft: DRAFT });
}

export function failed(
  retry: Partial<NonNullable<Submission['retry']>> = {},
  kind = 'ANALYSIS_FAILED',
): Submission {
  return submission({
    status: 'FAILED',
    statusChangedAt: '2026-12-10T09:15:04Z',
    failure: { kind: kind as 'ANALYSIS_FAILED' | 'ANALYSER_UNAVAILABLE' },
    retry: { allowed: false, availableInSeconds: 3, retriesUsed: 0, maxRetries: 5, ...retry },
  });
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
