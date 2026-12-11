import { fromSearchParams as readList, toSearchParams as writeList } from '../recipes/listQuery';
import type { Classification } from '../submissions/submissionsApi';

/** The Explore query as it appears in the URL: `?q=…&type=veg`, as in My Recipes (005 FR-019). */
export interface ExploreFilters {
  /** Search text; empty for no search. */
  q: string;
  classification: Classification | null;
}

/** Reads the URL; anything the server would refuse becomes the default. */
export function fromSearchParams(params: URLSearchParams): ExploreFilters {
  const { q, classification } = readList(params);
  return { q, classification };
}

/** Writes the URL, leaving defaults out. Explore has one order, so there is no sort. */
export function toSearchParams({ q, classification }: ExploreFilters): URLSearchParams {
  return writeList({ q, classification, sort: 'updated' });
}
