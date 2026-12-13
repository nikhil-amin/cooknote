import type { RecipePhoto } from '../../components/photo/types';
import { getJson } from '../../api/client';
import { type RecipeOutcome, recipeOutcome } from '../recipes/recipesApi';
import type { Classification, RecipeContent } from '../submissions/submissionsApi';

/** A public recipe as anyone sees it (005 contracts/public-recipes-api.md). */
export interface PublicRecipe extends RecipeContent {
  id: string;
  totalMinutes: number | null;
  creatorUsername: string;
  publishedAt: string;
  /** 008: the recipe's photo, or null. */
  photo: RecipePhoto | null;
}

/** One card of Explore. */
export interface PublicRecipeSummary {
  id: string;
  name: string;
  classification: Classification;
  totalMinutes: number | null;
  creatorUsername: string;
  photo: RecipePhoto | null;
}

export interface ExplorePage {
  items: PublicRecipeSummary[];
  /** Pass back to get the next page; null on the last one. */
  nextCursor: string | null;
}

export interface ExploreParams {
  /** Search text; empty for no search. */
  q?: string;
  classification?: Classification | null;
  size?: number;
}

export const EXPLORE_PAGE_SIZE = 20;

const BASE = '/api/v1/public/recipes';

/** GET /api/v1/public/recipes: one page, newest published first; default values are not sent. */
export async function listPublicRecipes(
  params: ExploreParams,
  cursor: string | null,
): Promise<RecipeOutcome<ExplorePage>> {
  const query = new URLSearchParams();
  if (params.q !== undefined && params.q !== '') {
    query.set('q', params.q);
  }
  if (params.classification !== undefined && params.classification !== null) {
    query.set('classification', params.classification);
  }
  if (cursor !== null) {
    query.set('cursor', cursor);
  }
  if (params.size !== undefined && params.size !== EXPLORE_PAGE_SIZE) {
    query.set('size', String(params.size));
  }
  const search = query.toString();
  return recipeOutcome(
    await getJson<ExplorePage>(search === '' ? BASE : `${BASE}?${search}`),
    (body) => Array.isArray(body.items),
  );
}

/** GET /api/v1/public/recipes/{id}: no sign-in needed. */
export async function getPublicRecipe(id: string): Promise<RecipeOutcome<PublicRecipe>> {
  return recipeOutcome(
    await getJson<PublicRecipe>(`${BASE}/${encodeURIComponent(id)}`),
    (body) => typeof body.id === 'string' && typeof body.creatorUsername === 'string',
  );
}
