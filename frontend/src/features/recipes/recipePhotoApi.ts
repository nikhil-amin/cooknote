import { deleteJson, putMultipart } from '../../api/client';
import type { RecipePhoto } from '../../components/photo/types';
import { toSubmissionFailure } from '../submissions/submissionsApi';
import { type RecipeOutcome, recipeOutcome } from './recipesApi';

/** What a photo change answers (008 contracts/photos-api.md `PUT /recipes/{id}/photo`). */
export interface PhotoChange {
  photo: RecipePhoto;
  /** The recipe's new updated time; its version does not change. */
  updatedAt: string;
}

const path = (id: string) => `/api/v1/recipes/${encodeURIComponent(id)}/photo`;

/** PUT /api/v1/recipes/{id}/photo: adds or replaces the photo at once (FR-003). */
export async function setRecipePhoto(id: string, file: File): Promise<RecipeOutcome<PhotoChange>> {
  const form = new FormData();
  form.append('photo', file);
  return recipeOutcome(
    await putMultipart<PhotoChange>(path(id), form),
    (body) => typeof body.photo === 'object' && body.photo !== null,
  );
}

/** DELETE /api/v1/recipes/{id}/photo: removes the photo; nothing changes when there is none. */
export async function removeRecipePhoto(id: string): Promise<RecipeOutcome<null>> {
  const result = await deleteJson<null>(path(id));
  if (result.kind === 'response' && result.ok) {
    return { ok: true, value: null };
  }
  return { ok: false, failure: toSubmissionFailure(result) };
}
