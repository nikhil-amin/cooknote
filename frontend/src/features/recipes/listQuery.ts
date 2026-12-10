import type { Classification } from '../submissions/submissionsApi';
import type { RecipeListParams, RecipeSort } from './recipesApi';

/** The My Recipes query as it appears in the URL: `?q=…&type=veg&sort=name` (FR-006). */

export const SEARCH_MAX = 200;

export const DEFAULT_QUERY: RecipeListParams = { q: '', classification: null, sort: 'updated' };

export const SORT_OPTIONS: { value: RecipeSort; label: string }[] = [
  { value: 'updated', label: 'Recently updated' },
  { value: 'newest', label: 'Newest first' },
  { value: 'oldest', label: 'Oldest first' },
  { value: 'name', label: 'Name A–Z' },
];

const TYPES: { value: string; classification: Classification }[] = [
  { value: 'veg', classification: 'VEG' },
  { value: 'nonveg', classification: 'NON_VEG' },
];

/** Reads the URL; anything the server would refuse becomes the default. */
export function fromSearchParams(params: URLSearchParams): RecipeListParams {
  const q = (params.get('q') ?? '').trim();
  const type = TYPES.find((option) => option.value === params.get('type'));
  const sort = SORT_OPTIONS.find((option) => option.value === params.get('sort'));
  return {
    q: Array.from(q).length > SEARCH_MAX || q.includes('\u0000') ? '' : q,
    classification: type?.classification ?? null,
    sort: sort?.value ?? 'updated',
  };
}

/** Writes the URL, leaving defaults out. */
export function toSearchParams(query: RecipeListParams): URLSearchParams {
  const params = new URLSearchParams();
  const q = query.q.trim();
  if (q !== '') {
    params.set('q', q);
  }
  const type = TYPES.find((option) => option.classification === query.classification);
  if (type !== undefined) {
    params.set('type', type.value);
  }
  if (query.sort !== 'updated') {
    params.set('sort', query.sort);
  }
  return params;
}
