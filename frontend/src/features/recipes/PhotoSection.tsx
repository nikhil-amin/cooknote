import { useEffect, useRef, useState } from 'react';
import { FieldErrorText } from '../../components/forms/TextField';
import { Icon } from '../../components/icons/Icon';
import { PhotoPlaceholder } from '../../components/photo/PhotoThumbnail';
import { RecipePhotoImage } from '../../components/photo/RecipePhotoImage';
import {
  ACCEPT_ATTRIBUTE,
  PHOTO_HINT,
  PHOTO_PROCESSING_BUSY,
  PHOTO_UPLOAD_FAILED,
  checkPhotoFile,
} from '../../components/photo/photoMessages';
import type { RecipePhoto } from '../../components/photo/types';
import { setRecipePhoto } from './recipePhotoApi';
import { getRecipe } from './recipesApi';
import { RemovePhotoDialog } from './RemovePhotoDialog';
import '../../components/photo/photo.css';
import './recipes.css';

/** A photo change for the page's recipe; `updatedAt` when it is known. */
export interface PhotoUpdate {
  photo: RecipePhoto | null;
  updatedAt?: string;
}

interface PhotoSectionProps {
  recipe: { id: string; name: string; photo: RecipePhoto | null };
  onChange: (update: PhotoUpdate) => void;
}

type State =
  | { kind: 'idle' }
  | { kind: 'uploading' }
  | { kind: 'rejected'; message: string }
  | { kind: 'failed'; file: File; message: string }
  | { kind: 'removed' };

/**
 * Add, replace or remove the photo of a saved recipe from its details (008 FR-003, FR-004;
 * contracts/ui-screens.md "Recipe details, owner view"). A chosen file is uploaded at once.
 */
export function PhotoSection({ recipe, onChange }: PhotoSectionProps) {
  const input = useRef<HTMLInputElement>(null);
  const addButton = useRef<HTMLButtonElement>(null);
  const [state, setState] = useState<State>({ kind: 'idle' });
  const busy = state.kind === 'uploading';
  const { photo } = recipe;

  useEffect(() => {
    if (state.kind === 'removed') {
      addButton.current?.focus();
    }
  }, [state.kind]);

  async function upload(file: File) {
    setState({ kind: 'uploading' });
    const outcome = await setRecipePhoto(recipe.id, file);
    if (outcome.ok) {
      setState({ kind: 'idle' });
      onChange(outcome.value);
    } else if (outcome.failure.transient) {
      setState({ kind: 'failed', file, message: PHOTO_UPLOAD_FAILED });
    } else if (outcome.failure.code === PHOTO_PROCESSING_BUSY) {
      // The server was too busy to look at the photo; the same file can simply be sent again.
      setState({ kind: 'failed', file, message: outcome.failure.message ?? PHOTO_UPLOAD_FAILED });
    } else {
      setState({ kind: 'rejected', message: outcome.failure.message ?? PHOTO_UPLOAD_FAILED });
    }
  }

  async function removed() {
    setState({ kind: 'removed' });
    onChange({ photo: null });
    // The removal changed the updated time; DELETE does not answer it.
    const fresh = await getRecipe(recipe.id);
    if (fresh.ok) {
      onChange({ photo: fresh.value.photo, updatedAt: fresh.value.updatedAt });
    }
  }

  const alert =
    state.kind === 'rejected' ? state.message : state.kind === 'failed' ? state.message : undefined;

  return (
    <section className="photo-section" aria-labelledby="photo-section-title">
      <h2 id="photo-section-title" className="visually-hidden">
        Photo
      </h2>
      {photo !== null ? (
        <RecipePhotoImage photo={photo} recipeName={recipe.name} />
      ) : (
        <div className="photo-frame photo-frame--details">
          <PhotoPlaceholder />
        </div>
      )}
      <div role="alert">
        {alert !== undefined && <FieldErrorText id="photo-section-error" message={alert} />}
      </div>
      <input
        ref={input}
        className="visually-hidden"
        type="file"
        accept={ACCEPT_ATTRIBUTE}
        tabIndex={-1}
        // Opened only through the visible button, so assistive technology sees one control.
        aria-hidden="true"
        aria-label={photo === null ? 'Add photo' : 'Replace photo'}
        disabled={busy}
        onChange={(event) => {
          const chosen = event.target.files?.[0];
          event.target.value = '';
          if (chosen === undefined) {
            return;
          }
          const problem = checkPhotoFile(chosen);
          if (problem !== null) {
            setState({ kind: 'rejected', message: problem });
            return;
          }
          void upload(chosen);
        }}
      />
      <div className="form__actions">
        {state.kind === 'failed' && (
          <button
            type="button"
            className="button button--primary"
            onClick={() => void upload(state.file)}
          >
            Try again
          </button>
        )}
        <button
          ref={addButton}
          type="button"
          className="button button--secondary"
          aria-describedby={photo === null ? 'photo-section-hint' : undefined}
          disabled={busy}
          onClick={() => input.current?.click()}
        >
          <Icon name="camera" />
          {photo === null ? 'Add photo' : 'Replace photo'}
        </button>
        {photo !== null && (
          <RemovePhotoDialog
            recipeId={recipe.id}
            disabled={busy}
            onRemoved={() => void removed()}
          />
        )}
      </div>
      {photo === null && (
        <p id="photo-section-hint" className="field__hint">
          {PHOTO_HINT}
        </p>
      )}
      <p className="visually-hidden" role="status">
        {state.kind === 'uploading' ? 'Uploading photo…' : ''}
        {state.kind === 'removed' ? 'Photo removed.' : ''}
      </p>
    </section>
  );
}
