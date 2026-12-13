import { type ApiResult, getJson, postJson, postMultipart, problemOf } from '../../api/client';
import { type FormFailure, toFailure } from '../account/accountApi';

/** contracts/submissions-api.md. */
export type SubmissionStatus =
  'PENDING_ANALYSIS' | 'PROCESSING' | 'FAILED' | 'ANALYSIS_READY' | 'SAVED';

export type Classification = 'VEG' | 'NON_VEG';

export interface Ingredient {
  name: string;
  quantity: string | null;
  unit: string | null;
}

/** The reviewed recipe sent to Save Recipe (no notes). */
export interface RecipeContent {
  name: string;
  classification: Classification;
  ingredients: Ingredient[];
  steps: string[];
  prepMinutes: number | null;
  cookMinutes: number | null;
  servings: string | null;
}

/** The analyzer's draft (analyzer-contract.md output schema). */
export interface Draft extends RecipeContent {
  notes: string[];
}

export interface RetryState {
  allowed: boolean;
  /** Seconds until a retry is allowed; 0 when allowed; null when the limit is reached. */
  availableInSeconds: number | null;
  retriesUsed: number;
  maxRetries: number;
}

export interface Submission {
  id: string;
  status: SubmissionStatus;
  originalText: string;
  submittedAt: string;
  statusChangedAt: string;
  failure: { kind: 'ANALYSIS_FAILED' | 'ANALYSER_UNAVAILABLE' } | null;
  retry: RetryState | null;
  draft: Draft | null;
  recipeId: string | null;
}

export interface SubmissionSummary {
  id: string;
  status: SubmissionStatus;
  submittedAt: string;
  textPreview: string;
}

export interface SubmissionPage {
  items: SubmissionSummary[];
  page: number;
  size: number;
  hasMore: boolean;
}

export interface SaveRecipeResult {
  recipeId: string;
  submission: Submission;
}

/** A failed submission request, with the members some codes carry. */
export interface SubmissionFailure extends FormFailure {
  /** SUBMISSION_ALREADY_SAVED: the existing recipe. */
  recipeId?: string;
  /** SUBMISSION_STATUS_CONFLICT: the current status. */
  currentStatus?: SubmissionStatus;
}

export type SubmissionOutcome<T> =
  { ok: true; value: T } | { ok: false; failure: SubmissionFailure };

/** Statuses the analysis is still working on: screens poll while one is shown. */
export function isOpen(status: SubmissionStatus): boolean {
  return status === 'PENDING_ANALYSIS' || status === 'PROCESSING';
}

/**
 * Turns an error path into the id of the field that shows it: `ingredients[2].name` becomes
 * `ingredients-2-name`, `steps[0]` becomes `steps-0`; plain names stay as they are.
 */
export function fieldKey(path: string): string {
  return path.replace(/\[(\d+)\]/g, '-$1').replace(/\./g, '-');
}

/** Maps a failed result like 002's `toFailure`, with error paths turned into field ids. */
export function toSubmissionFailure(result: ApiResult<unknown>): SubmissionFailure {
  const failure: SubmissionFailure = toFailure(result);
  const problem = problemOf(result);
  if (failure.code === 'VALIDATION_FAILED') {
    const fieldErrors: Partial<Record<string, string>> = {};
    for (const error of problem?.errors ?? []) {
      fieldErrors[fieldKey(error.field)] ??= error.message;
    }
    failure.fieldErrors = fieldErrors;
  }
  const extra = (problem ?? {}) as Record<string, unknown>;
  if (failure.code === 'RETRY_NOT_YET_AVAILABLE' && typeof extra.retryAfterSeconds === 'number') {
    failure.retryAfterSeconds = extra.retryAfterSeconds;
  }
  if (typeof extra.recipeId === 'string') {
    failure.recipeId = extra.recipeId;
  }
  if (typeof extra.currentStatus === 'string') {
    failure.currentStatus = extra.currentStatus as SubmissionStatus;
  }
  return failure;
}

function outcome<T>(
  result: ApiResult<T>,
  isValue: (body: unknown) => boolean,
): SubmissionOutcome<T> {
  if (result.kind === 'response' && result.ok && isValue(result.body)) {
    return { ok: true, value: result.body as T };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}

function isSubmission(value: unknown): boolean {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as Record<string, unknown>).id === 'string' &&
    typeof (value as Record<string, unknown>).status === 'string'
  );
}

const BASE = '/api/v1/submissions';

/** POST /api/v1/submissions: Analyse Recipe (FR-001). */
export async function submit(text: string): Promise<SubmissionOutcome<Submission>> {
  return outcome(await postJson<Submission>(BASE, { text }), isSubmission);
}

/** GET /api/v1/submissions/{id}: the endpoint the screens poll. */
export async function getSubmission(id: string): Promise<SubmissionOutcome<Submission>> {
  return outcome(await getJson<Submission>(`${BASE}/${encodeURIComponent(id)}`), isSubmission);
}

/**
 * POST /api/v1/submissions/{id}/recipe: Save Recipe (FR-023). With a photo (008 FR-002) it is one
 * multipart request with a `recipe` JSON part and a `photo` part; without one, JSON as before.
 */
export async function saveRecipe(
  id: string,
  content: RecipeContent,
  photo: File | null = null,
): Promise<SubmissionOutcome<SaveRecipeResult>> {
  const path = `${BASE}/${encodeURIComponent(id)}/recipe`;
  let result: ApiResult<SaveRecipeResult>;
  if (photo === null) {
    result = await postJson<SaveRecipeResult>(path, content);
  } else {
    const form = new FormData();
    form.append('recipe', new Blob([JSON.stringify(content)], { type: 'application/json' }));
    form.append('photo', photo);
    result = await postMultipart<SaveRecipeResult>(path, form);
  }
  return outcome(
    result,
    (body) =>
      typeof body === 'object' &&
      body !== null &&
      typeof (body as Record<string, unknown>).recipeId === 'string',
  );
}

/** POST /api/v1/submissions/{id}/retry: Retry Analysis (FR-015–FR-017); 202 or 200. */
export async function retrySubmission(id: string): Promise<SubmissionOutcome<Submission>> {
  return outcome(
    await postJson<Submission>(`${BASE}/${encodeURIComponent(id)}/retry`),
    isSubmission,
  );
}

export const PAGE_SIZE = 20;

/** GET /api/v1/submissions: open submissions, newest first (FR-020). */
export async function listSubmissions(
  page: number,
  size = PAGE_SIZE,
): Promise<SubmissionOutcome<SubmissionPage>> {
  return outcome(
    await getJson<SubmissionPage>(`${BASE}?page=${String(page)}&size=${String(size)}`),
    (body) =>
      typeof body === 'object' &&
      body !== null &&
      Array.isArray((body as Record<string, unknown>).items),
  );
}
