import type { Recipe, RecipePage, RecipeSummary } from './recipesApi';

export const RECIPE_ID = '0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c';

export function recipe(overrides: Partial<Recipe> = {}): Recipe {
  return {
    id: RECIPE_ID,
    name: 'Paneer Butter Masala',
    classification: 'VEG',
    ingredients: [
      { name: 'paneer', quantity: '200', unit: 'g' },
      { name: 'onions', quantity: 'two', unit: null },
      { name: 'salt', quantity: null, unit: null },
    ],
    steps: ['Heat the butter.', 'Add the paneer.'],
    prepMinutes: 10,
    cookMinutes: 20,
    totalMinutes: 30,
    servings: 'Serves 4',
    createdAt: '2026-12-01T09:15:02Z',
    updatedAt: '2026-12-10T09:20:11Z',
    version: 3,
    visibility: 'PRIVATE',
    publishedAt: null,
    photo: null,
    ...overrides,
  };
}

export function summary(overrides: Partial<RecipeSummary> = {}): RecipeSummary {
  return {
    id: RECIPE_ID,
    name: 'Paneer Butter Masala',
    classification: 'VEG',
    totalMinutes: 30,
    updatedAt: '2026-12-10T09:20:11Z',
    visibility: 'PRIVATE',
    photo: null,
    ...overrides,
  };
}

export function page(items: RecipeSummary[], hasMore = false, number = 0): RecipePage {
  return { items, page: number, size: 20, hasMore };
}
