import type { RecipePhoto } from '../../components/photo/types';
import { fitPhotoForUpload } from '../../components/photo/fitPhotoForUpload';
import {
  type ApiResult,
  deleteJson,
  getJson,
  postJson,
  postMultipart,
  problemOf,
  putMultipart,
} from '../../api/client';
import { type FormFailure, toFailure } from '../account/accountApi';

export type SubmissionStatus = 'PENDING_ANALYSIS' | 'PROCESSING' | 'FAILED' | 'SAVED';

export type Classification = 'VEG' | 'NON_VEG';

export interface Ingredient {
  name: string;
  quantity: string | null;
  unit: string | null;
}

/** The structured values of a recipe. */
export interface RecipeContent {
  name: string;
  classification: Classification;
  ingredients: Ingredient[];
  steps: string[];
  prepMinutes: number | null;
  cookMinutes: number | null;
  servings: string | null;
}

/** The three texts the user writes, in their own words. */
export interface RecipeEntry {
  title: string;
  ingredients: string;
  method: string;
}

/** A change to an unfinished entry: the texts, the loaded version and what happens to the photo. */
export interface EntryUpdate extends RecipeEntry {
  version: number;
  removePhoto: boolean;
}

/** In order of precedence. */
export type BlockedBy = 'NOT_CONFIGURED' | 'BUDGET' | 'DAILY_LIMIT' | 'COOLDOWN' | 'RETRY_LIMIT';

export interface RetryState {
  allowed: boolean;
  /** Seconds until a retry is allowed; 0 when allowed; null when nobody can say when. */
  availableInSeconds: number | null;
  /** Why a retry is not allowed now; null when it is. */
  blockedBy: BlockedBy | null;
  retriesUsed: number;
  maxRetries: number;
}

/** Why an entry cannot be changed now. */
export type LockReason = 'ANALYSING' | 'RETRY_LIMIT_REACHED' | 'SAVED';

export interface Submission {
  id: string;
  status: SubmissionStatus;
  /** Null only for entries created before the three-field entry form (V12), like `ingredients`. */
  title: string | null;
  ingredients: string | null;
  method: string;
  /** Sent back with an edit, so a stale one is refused. */
  version: number;
  photo: RecipePhoto | null;
  submittedAt: string;
  statusChangedAt: string;
  editable: boolean;
  lockReason: LockReason | null;
  failure: { kind: 'ANALYSIS_FAILED' | 'ANALYSER_UNAVAILABLE' | 'DAILY_LIMIT_REACHED' } | null;
  retry: RetryState | null;
  recipeId: string | null;
}

/** What the entry form needs to know before it sends. */
export interface SubmissionSettings {
  /** The most code points title, ingredients and method may hold together. */
  maxEntryCharacters: number;
  /** Whether AI analysis is set up; without it, entries wait. */
  aiConfigured: boolean;
  /** The name of the outside provider the texts are sent to; null when there is none. */
  aiProvider: string | null;
  /** Whether an AI model on the server's own machine or network analyses them. */
  aiLocal: boolean;
}

export interface SubmissionSummary {
  id: string;
  status: SubmissionStatus;
  title: string;
  photo: RecipePhoto | null;
  submittedAt: string;
}

export interface SubmissionPage {
  items: SubmissionSummary[];
  page: number;
  size: number;
  hasMore: boolean;
}

/** A failed submission request, with the members some codes carry. */
export interface SubmissionFailure extends FormFailure {
  /** SUBMISSION_ALREADY_SAVED: the existing recipe. */
  recipeId?: string;
  /** SUBMISSION_STATUS_CONFLICT and SUBMISSION_LOCKED: the current status. */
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

const path = (id: string) => `${BASE}/${encodeURIComponent(id)}`;

/** An `entry` JSON part and, when there is one, a `photo` part, made small enough to upload. */
async function entryForm(entry: RecipeEntry, photo: File | null): Promise<FormData> {
  const form = new FormData();
  form.append('entry', new Blob([JSON.stringify(entry)], { type: 'application/json' }));
  if (photo !== null) {
    form.append('photo', await fitPhotoForUpload(photo));
  }
  return form;
}

/** POST /api/v1/submissions: Add recipe. With a photo it is one multipart request. */
export async function submit(
  entry: RecipeEntry,
  photo: File | null = null,
): Promise<SubmissionOutcome<Submission>> {
  const result =
    photo === null
      ? await postJson<Submission>(BASE, entry)
      : await postMultipart<Submission>(BASE, await entryForm(entry, photo));
  return outcome(result, isSubmission);
}

/** GET /api/v1/submissions/{id}: the endpoint the screens poll. */
export async function getSubmission(id: string): Promise<SubmissionOutcome<Submission>> {
  return outcome(await getJson<Submission>(path(id)), isSubmission);
}

/** PUT /api/v1/submissions/{id}: the texts and the photo change together. */
export async function updateEntry(
  id: string,
  update: EntryUpdate,
  photo: File | null = null,
): Promise<SubmissionOutcome<Submission>> {
  return outcome(
    await putMultipart<Submission>(path(id), await entryForm(update, photo)),
    isSubmission,
  );
}

/** DELETE /api/v1/submissions/{id}: permanent. */
export async function deleteEntry(id: string): Promise<SubmissionOutcome<null>> {
  const result = await deleteJson<null>(path(id));
  if (result.kind === 'response' && result.ok) {
    return { ok: true, value: null };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}

/** POST /api/v1/submissions/{id}/retry: Retry Analysis; 202 or 200. */
export async function retrySubmission(id: string): Promise<SubmissionOutcome<Submission>> {
  return outcome(await postJson<Submission>(`${path(id)}/retry`), isSubmission);
}

/** GET /api/v1/submissions/settings: the form's character limit and the AI notice. */
export async function getSubmissionSettings(): Promise<SubmissionOutcome<SubmissionSettings>> {
  return outcome(
    await getJson<SubmissionSettings>(`${BASE}/settings`),
    (body) =>
      typeof body === 'object' &&
      body !== null &&
      typeof (body as Record<string, unknown>).maxEntryCharacters === 'number',
  );
}

const PAGE_SIZE = 20;

/** GET /api/v1/submissions: unfinished entries, newest first. */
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
