import { useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { deleteRecipe } from './recipesApi';
import './recipes.css';

/** The FR-REC-05 confirmation text, unchanged (owner decision, 004 spec). */
export const DELETE_WARNING =
  'This recipe will be permanently deleted. It will disappear from Explore, be removed from all ' +
  'Saved collections, and its photo will be deleted. This cannot be undone.';

/**
 * The Delete button and its confirmation (004 FR-013, FR-014; research R11). A native modal
 * dialog keeps focus inside and the page behind it inert.
 */
export function DeleteRecipeDialog({ recipeId }: { recipeId: string }) {
  const navigate = useNavigate();
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const cancel = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function open() {
    setError(null);
    dialog.current?.showModal();
    cancel.current?.focus();
  }

  function close() {
    if (!busy) {
      dialog.current?.close();
    }
  }

  async function confirm() {
    setBusy(true);
    setError(null);
    const outcome = await deleteRecipe(recipeId);
    if (outcome.ok || outcome.failure.code === 'RECIPE_NOT_FOUND') {
      const flash = outcome.ok ? 'Recipe deleted.' : 'This recipe no longer exists.';
      // Replaces the entry, so Back does not return to the deleted recipe.
      void navigate('/', { replace: true, state: { flash } });
      return;
    }
    setBusy(false);
    setError(outcome.failure.message ?? null);
  }

  return (
    <>
      <button
        ref={trigger}
        type="button"
        className="button button--danger actions__apart"
        onClick={open}
      >
        Delete
      </button>
      <dialog
        ref={dialog}
        className="confirm-dialog"
        aria-labelledby="delete-recipe-title"
        aria-describedby="delete-recipe-warning"
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.preventDefault();
            close();
          }
        }}
        onCancel={(event) => {
          if (busy) {
            event.preventDefault();
          }
        }}
        onClose={() => trigger.current?.focus()}
      >
        <h2 id="delete-recipe-title">Delete this recipe?</h2>
        <p id="delete-recipe-warning">{DELETE_WARNING}</p>
        {error !== null && (
          <p className="notice notice--warning" role="alert">
            {error}
          </p>
        )}
        <div className="form__actions">
          <button ref={cancel} type="button" className="button button--secondary" onClick={close}>
            Cancel
          </button>
          <button
            type="button"
            className="button button--danger actions__apart"
            disabled={busy}
            onClick={() => void confirm()}
          >
            {busy ? 'Deleting…' : 'Delete recipe'}
          </button>
        </div>
      </dialog>
    </>
  );
}
