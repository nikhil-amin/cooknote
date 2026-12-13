import { useRef, useState } from 'react';
import { deleteEntry, type SubmissionFailure } from './submissionsApi';
import '../recipes/recipes.css';

export const DELETE_ENTRY_WARNING =
  'Your text and photo will be permanently deleted. This cannot be undone.';

/**
 * Delete and its confirmation for an unfinished entry (010 FR-017; contracts/ui-screens.md), a
 * native modal dialog like the recipe's. A refusal because the entry changed closes the dialog and
 * hands the failure back, so the page can show the current state.
 */
export function DeleteEntryDialog({
  entryId,
  onDeleted,
  onRefused,
}: {
  entryId: string;
  onDeleted: () => void;
  onRefused: (failure: SubmissionFailure) => void;
}) {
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
    const outcome = await deleteEntry(entryId);
    setBusy(false);
    if (outcome.ok) {
      dialog.current?.close();
      onDeleted();
    } else if (outcome.failure.transient) {
      setError(outcome.failure.message ?? null);
    } else {
      dialog.current?.close();
      onRefused(outcome.failure);
    }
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
        aria-labelledby="delete-entry-title"
        aria-describedby="delete-entry-warning"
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
        <h2 id="delete-entry-title">Delete this recipe?</h2>
        <p id="delete-entry-warning">{DELETE_ENTRY_WARNING}</p>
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
            {busy ? 'Deleting…' : 'Delete'}
          </button>
        </div>
      </dialog>
    </>
  );
}
