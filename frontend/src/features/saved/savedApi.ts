import { deleteJson, getJson, putJson } from '../../api/client';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { type RecipeOutcome, recipeOutcome } from '../recipes/recipesApi';
import { toSubmissionFailure } from '../submissions/submissionsApi';

/** Whether the signed-in user has saved a recipe (006 contracts/bookmarks-api.md). */
export interface BookmarkState {
  recipeId: string;
  saved: boolean;
  savedAt: string | null;
}

/** A page of the Saved list, newest saved first, in the Explore card shape. */
export interface SavedRecipes {
  items: PublicRecipeSummary[];
  /** Pass back to get the next page; null on the last one. */
  nextCursor: string | null;
}

const BASE = '/api/v1/bookmarks';

const path = (id: string) => `${BASE}/${encodeURIComponent(id)}`;

const isState = (body: Record<string, unknown>) => typeof body.saved === 'boolean';

/** GET /api/v1/bookmarks/{id}. */
export async function getSavedState(id: string): Promise<RecipeOutcome<BookmarkState>> {
  return recipeOutcome(await getJson<BookmarkState>(path(id)), isState);
}

/** PUT /api/v1/bookmarks/{id}: saving twice changes nothing. */
export async function saveRecipe(id: string): Promise<RecipeOutcome<BookmarkState>> {
  return recipeOutcome(await putJson<BookmarkState>(path(id)), isState);
}

/** DELETE /api/v1/bookmarks/{id}: succeeds whether or not the recipe was saved. */
export async function removeSaved(id: string): Promise<RecipeOutcome<null>> {
  const result = await deleteJson<null>(path(id));
  if (result.kind === 'response' && result.ok) {
    return { ok: true, value: null };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}

/** GET /api/v1/bookmarks: one page of 20. */
export async function listSaved(cursor: string | null): Promise<RecipeOutcome<SavedRecipes>> {
  const url = cursor === null ? BASE : `${BASE}?${new URLSearchParams({ cursor }).toString()}`;
  return recipeOutcome(await getJson<SavedRecipes>(url), (body) => Array.isArray(body.items));
}
