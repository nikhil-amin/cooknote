import { type ApiResult, getJson, postJson, problemOf } from '../../api/client';
import { type FormFailure, toFailure } from '../account/accountApi';
import type { SubmissionStatus } from '../submissions/submissionsApi';

/** The statuses an administrator can see: saved submissions are never shown (009 FR-012). */
export type AdminStatus = Exclude<SubmissionStatus, 'SAVED'>;

export type AttemptTrigger = 'SUBMISSION' | 'OWNER_RETRY' | 'RECOVERY' | 'ADMIN_RETRY';

export type AttemptOutcome = 'IN_PROGRESS' | 'SUCCEEDED' | 'FAILED' | 'INTERRUPTED';

/** contracts/admin-api.md, the attempt of a submission. */
export interface AdminAttempt {
  number: number;
  trigger: AttemptTrigger;
  triggeredByUsername: string | null;
  startedAt: string;
  finishedAt: string | null;
  outcome: AttemptOutcome;
  failureCategory: string | null;
  failureDetail: string | null;
}

/** contracts/admin-api.md, submission details. There is never a draft or recipe. */
export interface AdminSubmission {
  id: string;
  status: AdminStatus;
  ownerUsername: string;
  submittedAt: string;
  statusChangedAt: string;
  /** Null, like ingredients, only for an entry created before feature 010. */
  title: string | null;
  ingredients: string | null;
  method: string;
  attempts: AdminAttempt[];
}

export interface AdminFailure extends FormFailure {
  /** SUBMISSION_STATUS_CONFLICT: the current status. */
  currentStatus?: AdminStatus;
}

export type AdminOutcome<T> = { ok: true; value: T } | { ok: false; failure: AdminFailure };

/** A retry answered with 202 (`accepted`) or 200 (already queued or running). */
export type RetryOutcome =
  { ok: true; accepted: boolean; value: AdminSubmission } | { ok: false; failure: AdminFailure };

const SUBMISSIONS = '/api/v1/admin/submissions';

function toAdminFailure(result: ApiResult<unknown>): AdminFailure {
  const failure: AdminFailure = toFailure(result);
  const extra = (problemOf(result) ?? {}) as Record<string, unknown>;
  if (typeof extra.currentStatus === 'string') {
    failure.currentStatus = extra.currentStatus as AdminStatus;
  }
  if (typeof extra.retryAfterSeconds === 'number') {
    failure.retryAfterSeconds = extra.retryAfterSeconds;
  }
  return failure;
}

function isSubmission(value: unknown): value is AdminSubmission {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>).method === 'string' &&
    Array.isArray((value as Record<string, unknown>).attempts)
  );
}

/** GET /api/v1/admin/submissions/{id}: opening it is audited. */
export async function getSubmission(id: string): Promise<AdminOutcome<AdminSubmission>> {
  const result = await getJson<AdminSubmission>(`${SUBMISSIONS}/${encodeURIComponent(id)}`);
  if (result.kind === 'response' && result.ok && isSubmission(result.body)) {
    return { ok: true, value: result.body };
  }
  return { ok: false, failure: toAdminFailure(result) };
}

/** contracts/admin-api.md, where a submission stands: no content. */
export interface AdminSubmissionState {
  id: string;
  status: AdminStatus;
  statusChangedAt: string;
}

/**
 * GET /api/v1/admin/submissions/{id}/status: for polling. Not audited, so the details page reads
 * the audited details again only when this changes (FR-018).
 */
export async function getSubmissionState(id: string): Promise<AdminOutcome<AdminSubmissionState>> {
  const result = await getJson<AdminSubmissionState>(
    `${SUBMISSIONS}/${encodeURIComponent(id)}/status`,
  );
  const body = result.kind === 'response' && result.ok ? (result.body as unknown) : null;
  if (
    typeof body === 'object' &&
    body !== null &&
    typeof (body as Record<string, unknown>).status === 'string' &&
    typeof (body as Record<string, unknown>).statusChangedAt === 'string'
  ) {
    return { ok: true, value: body as AdminSubmissionState };
  }
  return { ok: false, failure: toAdminFailure(result) };
}

/** POST /api/v1/admin/submissions/{id}/retry (FR-015, FR-016). */
export async function retrySubmission(id: string): Promise<RetryOutcome> {
  const result = await postJson<AdminSubmission>(`${SUBMISSIONS}/${encodeURIComponent(id)}/retry`);
  if (result.kind === 'response' && result.ok && isSubmission(result.body)) {
    return { ok: true, accepted: result.status === 202, value: result.body };
  }
  return { ok: false, failure: toAdminFailure(result) };
}

/** contracts/admin-api.md, one row of a status list. */
export interface AdminSummary {
  id: string;
  status: AdminStatus;
  ownerUsername: string;
  submittedAt: string;
  statusChangedAt: string;
  attemptCount: number;
  /** The entry's title, or a preview of the method for an entry without one. */
  title: string;
}

export interface AdminSummaryPage {
  items: AdminSummary[];
  nextCursor: string | null;
}

/** GET /api/v1/admin/submissions: one status, newest status change first (FR-011). */
export async function listSubmissions(
  status: AdminStatus,
  cursor: string | null,
): Promise<AdminOutcome<AdminSummaryPage>> {
  const params = new URLSearchParams({ status });
  if (cursor !== null) {
    params.set('cursor', cursor);
  }
  const result = await getJson<AdminSummaryPage>(`${SUBMISSIONS}?${params.toString()}`);
  if (
    result.kind === 'response' &&
    result.ok &&
    Array.isArray((result.body as AdminSummaryPage | null)?.items)
  ) {
    return { ok: true, value: result.body as AdminSummaryPage };
  }
  return { ok: false, failure: toAdminFailure(result) };
}

/** contracts/admin-api.md, the dashboard figures. */
export interface AdminFigures {
  totalUsers: number;
  totalRecipes: number;
  pendingSubmissions: number;
  failedSubmissions: number;
  /** This month's AI use (012 FR-017); amounts are US dollars with two decimals. */
  ai: {
    /** Whether AI analysis is set up (014 FR-010). */
    configured: boolean;
    monthSpendUsd: string;
    monthBudgetUsd: string;
    monthLiveAttempts: number;
    budgetReached: boolean;
  };
}

/** GET /api/v1/admin/dashboard (FR-010). */
export async function getDashboard(): Promise<AdminOutcome<AdminFigures>> {
  const result = await getJson<AdminFigures>('/api/v1/admin/dashboard');
  if (
    result.kind === 'response' &&
    result.ok &&
    typeof (result.body as AdminFigures | null)?.totalUsers === 'number' &&
    typeof (result.body as AdminFigures).ai === 'object'
  ) {
    return { ok: true, value: result.body as AdminFigures };
  }
  return { ok: false, failure: toAdminFailure(result) };
}
