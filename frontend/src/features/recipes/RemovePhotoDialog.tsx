import { useRef, useState } from 'react';
import { removeRecipePhoto } from './recipePhotoApi';
import './recipes.css';

export const REMOVE_PHOTO_WARNING =
  'The photo will be deleted from this recipe everywhere it appears. This cannot be undone.';

interface RemovePhotoDialogProps {
  recipeId: string;
  disabled: boolean;
  /** Called after the photo was removed; the dialog is closed by then. */
  onRemoved: () => void;
}

/**
 * The Remove photo button and its confirmation (008 contracts/ui-screens.md `RemovePhotoDialog`).
 * A native modal dialog, as `DeleteRecipeDialog`, keeps focus inside and the page behind it inert.
 */
export function RemovePhotoDialog({ recipeId, disabled, onRemoved }: RemovePhotoDialogProps) {
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const keep = useRef<HTMLButtonElement>(null);
  const removed = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  function open() {
    setError(null);
    removed.current = false;
    dialog.current?.showModal();
    keep.current?.focus();
  }

  function close() {
    if (!busy) {
      dialog.current?.close();
    }
  }

  async function confirm() {
    setBusy(true);
    setError(null);
    const outcome = await removeRecipePhoto(recipeId);
    setBusy(false);
    if (outcome.ok) {
      removed.current = true;
      dialog.current?.close();
      onRemoved();
      return;
    }
    setError(outcome.failure.message ?? null);
  }

  return (
    <>
      <button
        ref={trigger}
        type="button"
        className="button button--danger actions__apart"
        disabled={disabled}
        onClick={open}
      >
        Remove photo
      </button>
      <dialog
        ref={dialog}
        className="confirm-dialog"
        aria-labelledby="remove-photo-title"
        aria-describedby="remove-photo-warning"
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
        onClose={() => {
          // After a removal the button is gone; the section moves focus instead.
          if (!removed.current) {
            trigger.current?.focus();
          }
        }}
      >
        <h2 id="remove-photo-title">Remove this photo?</h2>
        <p id="remove-photo-warning">{REMOVE_PHOTO_WARNING}</p>
        {error !== null && (
          <p className="notice notice--warning" role="alert">
            {error}
          </p>
        )}
        <div className="form__actions">
          <button
            type="button"
            className="button button--danger"
            disabled={busy}
            onClick={() => void confirm()}
          >
            {busy ? 'Removing…' : 'Remove photo'}
          </button>
          <button ref={keep} type="button" className="button button--secondary" onClick={close}>
            Keep photo
          </button>
        </div>
      </dialog>
    </>
  );
}
