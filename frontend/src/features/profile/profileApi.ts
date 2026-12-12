import { type ApiResult, getJson } from '../../api/client';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { recipeOutcome } from '../recipes/recipesApi';
import type { SubmissionFailure } from '../submissions/submissionsApi';

/** What a profile says about its user (007 contracts/profiles-api.md). */
export interface ProfileSummary {
  /** As the user typed it, whatever letter case the address used. */
  username: string;
  publishedRecipeCount: number;
}

export interface ProfileRecipes {
  items: PublicRecipeSummary[];
  /** Pass back to get the next page; null on the last one. */
  nextCursor: string | null;
}

export type ProfileOutcome<T> =
  | { kind: 'ok'; value: T }
  /** No public profile at this address, for whatever reason. */
  | { kind: 'not-found' }
  | { kind: 'error'; failure: SubmissionFailure };

const path = (username: string) => `/api/v1/public/profiles/${encodeURIComponent(username)}`;

function profileOutcome<T>(
  result: ApiResult<T>,
  isValue: (body: Record<string, unknown>) => boolean,
): ProfileOutcome<T> {
  const outcome = recipeOutcome(result, isValue);
  if (outcome.ok) {
    return { kind: 'ok', value: outcome.value };
  }
  return outcome.failure.code === 'PROFILE_NOT_FOUND'
    ? { kind: 'not-found' }
    : { kind: 'error', failure: outcome.failure };
}

/** GET /api/v1/public/profiles/{username}: no sign-in needed. */
export async function getProfile(username: string): Promise<ProfileOutcome<ProfileSummary>> {
  return profileOutcome(
    await getJson<ProfileSummary>(path(username)),
    (body) => typeof body.username === 'string' && typeof body.publishedRecipeCount === 'number',
  );
}

/** GET /api/v1/public/profiles/{username}/recipes: one page, newest published first. */
export async function listProfileRecipes(
  username: string,
  cursor: string | null = null,
): Promise<ProfileOutcome<ProfileRecipes>> {
  const query = cursor === null ? '' : `?${new URLSearchParams({ cursor }).toString()}`;
  return profileOutcome(
    await getJson<ProfileRecipes>(`${path(username)}/recipes${query}`),
    (body) => Array.isArray(body.items),
  );
}
