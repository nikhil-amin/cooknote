import { type ApiResult, deleteJson, getJson, putJson } from '../../api/client';
import {
  type Classification,
  type RecipeContent,
  type SubmissionFailure,
  toSubmissionFailure,
} from '../submissions/submissionsApi';

/** contracts/recipes-api.md. */
export interface Recipe extends RecipeContent {
  id: string;
  /** Preparation plus cooking when both are set. */
  totalMinutes: number | null;
  createdAt: string;
  updatedAt: string;
  /** Sent back on edit, so a stale edit is refused. */
  version: number;
}

export interface RecipeSummary {
  id: string;
  name: string;
  classification: Classification;
  totalMinutes: number | null;
  updatedAt: string;
}

export interface RecipePage {
  items: RecipeSummary[];
  page: number;
  size: number;
  hasMore: boolean;
}

export type RecipeSort = 'updated' | 'newest' | 'oldest' | 'name';

export interface RecipeListParams {
  /** Search text; empty for no search. */
  q: string;
  classification: Classification | null;
  sort: RecipeSort;
}

/** `code` is `RECIPE_NOT_FOUND`, `RECIPE_VERSION_CONFLICT` or one of the shared codes. */
export type RecipeOutcome<T> = { ok: true; value: T } | { ok: false; failure: SubmissionFailure };

export const RECIPE_PAGE_SIZE = 20;

const BASE = '/api/v1/recipes';

const path = (id: string) => `${BASE}/${encodeURIComponent(id)}`;

function outcome<T>(
  result: ApiResult<T>,
  isValue: (body: Record<string, unknown>) => boolean,
): RecipeOutcome<T> {
  if (
    result.kind === 'response' &&
    result.ok &&
    typeof result.body === 'object' &&
    result.body !== null &&
    isValue(result.body as Record<string, unknown>)
  ) {
    return { ok: true, value: result.body as T };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}

const isRecipe = (body: Record<string, unknown>) =>
  typeof body.id === 'string' && typeof body.version === 'number';

/** GET /api/v1/recipes: one page of My Recipes; default values are not sent. */
export async function listRecipes(
  params: RecipeListParams,
  page: number,
): Promise<RecipeOutcome<RecipePage>> {
  const query = new URLSearchParams();
  if (params.q !== '') {
    query.set('q', params.q);
  }
  if (params.classification !== null) {
    query.set('classification', params.classification);
  }
  if (params.sort !== 'updated') {
    query.set('sort', params.sort);
  }
  query.set('page', String(page));
  query.set('size', String(RECIPE_PAGE_SIZE));
  return outcome(await getJson<RecipePage>(`${BASE}?${query.toString()}`), (body) =>
    Array.isArray(body.items),
  );
}

/** GET /api/v1/recipes/{id}. */
export async function getRecipe(id: string): Promise<RecipeOutcome<Recipe>> {
  return outcome(await getJson<Recipe>(path(id)), isRecipe);
}

/** PUT /api/v1/recipes/{id}: replaces the content if the recipe is still at `version`. */
export async function updateRecipe(
  id: string,
  content: RecipeContent,
  version: number,
): Promise<RecipeOutcome<Recipe>> {
  return outcome(await putJson<Recipe>(path(id), { ...content, version }), isRecipe);
}

/** DELETE /api/v1/recipes/{id}: permanent. */
export async function deleteRecipe(id: string): Promise<RecipeOutcome<null>> {
  const result = await deleteJson<null>(path(id));
  if (result.kind === 'response' && result.ok) {
    return { ok: true, value: null };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}
