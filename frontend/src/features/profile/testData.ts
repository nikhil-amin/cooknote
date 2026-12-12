import type { PublicRecipeSummary } from '../explore/exploreApi';
import type { ProfileRecipes, ProfileSummary } from './profileApi';

export function profileSummary(overrides: Partial<ProfileSummary> = {}): ProfileSummary {
  return { username: 'asha_cooks', publishedRecipeCount: 1, ...overrides };
}

export function profileRecipes(
  items: PublicRecipeSummary[],
  nextCursor: string | null = null,
): ProfileRecipes {
  return { items, nextCursor };
}
