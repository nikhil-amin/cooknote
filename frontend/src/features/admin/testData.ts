import type { AdminAttempt, AdminSubmission, AdminSummary } from './adminApi';

export const SUBMISSION_ID = '6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c';

export function attempt(overrides: Partial<AdminAttempt> = {}): AdminAttempt {
  return {
    number: 1,
    trigger: 'SUBMISSION',
    triggeredByUsername: null,
    startedAt: '2026-12-13T09:15:03Z',
    finishedAt: '2026-12-13T09:15:04Z',
    outcome: 'FAILED',
    failureCategory: 'PROVIDER_ERROR',
    failureDetail: 'Simulated provider error',
    ...overrides,
  };
}

export function adminSubmission(overrides: Partial<AdminSubmission> = {}): AdminSubmission {
  return {
    id: SUBMISSION_ID,
    status: 'FAILED',
    ownerUsername: 'priya_cooks',
    submittedAt: '2026-12-13T09:15:02Z',
    statusChangedAt: '2026-12-13T09:15:40Z',
    title: 'Onion fry',
    ingredients: '2 onions\n1 tbsp oil',
    method: 'Chop two <b>onions</b>.\nFry until golden.',
    attempts: [attempt()],
    ...overrides,
  };
}

export function summary(overrides: Partial<AdminSummary> = {}): AdminSummary {
  return {
    id: SUBMISSION_ID,
    status: 'FAILED',
    ownerUsername: 'priya_cooks',
    submittedAt: '2026-12-13T09:15:02Z',
    statusChangedAt: '2026-12-13T09:15:40Z',
    attemptCount: 3,
    title: 'Onion fry',
    ...overrides,
  };
}
