import type { AdminStatus, AttemptOutcome, AttemptTrigger } from './adminApi';

/** Every status is shown as words, never by colour alone (009 FR-021). */
export const STATUS_LABELS: Record<AdminStatus, string> = {
  PENDING_ANALYSIS: 'Waiting',
  PROCESSING: 'In progress',
  FAILED: 'Failed',
  ANALYSIS_READY: 'Ready for review',
};

export const OUTCOME_LABELS: Record<AttemptOutcome, string> = {
  IN_PROGRESS: 'In progress',
  SUCCEEDED: 'Succeeded',
  FAILED: 'Failed',
  INTERRUPTED: 'Interrupted',
};

export function triggerLabel(trigger: AttemptTrigger, username: string | null): string {
  switch (trigger) {
    case 'SUBMISSION':
      return 'Submission';
    case 'OWNER_RETRY':
      return 'Owner retry';
    case 'RECOVERY':
      return 'Automatic recovery';
    case 'ADMIN_RETRY':
      return username === null ? 'Admin retry' : `Admin retry by ${username}`;
  }
}

/** `PROVIDER_ERROR` → "Provider error". */
export function categoryLabel(category: string): string {
  const words = category.replace(/_/g, ' ').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

const DATE_TIME = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' });

/** The local date and time, for example "Dec 13, 2026, 2:45 PM". */
export function formatDateTime(instant: string): string {
  return DATE_TIME.format(new Date(instant));
}
