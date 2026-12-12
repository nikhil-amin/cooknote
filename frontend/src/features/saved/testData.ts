import type { PublicRecipeSummary } from '../explore/exploreApi';
import { RECIPE_ID } from '../recipes/testData';
import type { BookmarkState, SavedRecipes } from './savedApi';

export function savedState(saved: boolean): BookmarkState {
  return { recipeId: RECIPE_ID, saved, savedAt: saved ? '2026-12-11T10:15:30Z' : null };
}

export function savedPage(
  items: PublicRecipeSummary[],
  nextCursor: string | null = null,
): SavedRecipes {
  return { items, nextCursor };
}
