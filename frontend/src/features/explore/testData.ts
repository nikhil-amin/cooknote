import { RECIPE_ID } from '../recipes/testData';
import type { ExplorePage, PublicRecipe, PublicRecipeSummary } from './exploreApi';

export function card(overrides: Partial<PublicRecipeSummary> = {}): PublicRecipeSummary {
  return {
    id: RECIPE_ID,
    name: 'Paneer Butter Masala',
    classification: 'VEG',
    totalMinutes: 30,
    creatorUsername: 'asha_cooks',
    photo: null,
    ...overrides,
  };
}

export function explorePage(
  items: PublicRecipeSummary[],
  nextCursor: string | null = null,
): ExplorePage {
  return { items, nextCursor };
}

export function publicRecipe(overrides: Partial<PublicRecipe> = {}): PublicRecipe {
  return {
    id: RECIPE_ID,
    name: 'Paneer Butter Masala',
    classification: 'VEG',
    ingredients: [
      { name: 'paneer', quantity: '200', unit: 'g' },
      { name: 'salt', quantity: null, unit: null },
    ],
    steps: ['Heat the butter.', 'Add the paneer.'],
    prepMinutes: 10,
    cookMinutes: 20,
    totalMinutes: 30,
    servings: 'Serves 4',
    creatorUsername: 'asha_cooks',
    publishedAt: '2026-12-11T08:00:00Z',
    photo: null,
    ...overrides,
  };
}
