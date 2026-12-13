import { useRef, useState } from 'react';
import { Link } from 'react-router';
import { Icon, type IconName } from '../../components/icons/Icon';
import { setVisibility, type VisibilityState } from './recipesApi';
import './recipes.css';

/** The FR-PUB-05 confirmation text, unchanged. */
export const MAKE_PRIVATE_WARNING =
  'Making this recipe private will remove it from the Saved collections of everyone who ' +
  'bookmarked it.';

/** A button of the caller's own in place of "Make private", such as a card's switch. */
export interface MakePrivateTrigger {
  label: string;
  accessibleName: string;
  /** Drawn before the label; decorative. */
  icon?: IconName;
  className?: string;
  /** Decides what the button does; `openDialog` asks for the confirmation. */
  onClick: (openDialog: () => void) => void;
}

/**
 * The Make private button and its confirmation (005 FR-005, research R13), built like the delete
 * confirmation: a native modal dialog that keeps focus inside and the page behind it inert.
 */
export function MakePrivateDialog({
  recipeId,
  onMadePrivate,
  trigger: custom,
}: {
  recipeId: string;
  onMadePrivate: (change: VisibilityState) => void;
  trigger?: MakePrivateTrigger;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const cancel = useRef<HTMLButtonElement>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [gone, setGone] = useState(false);

  function open() {
    setError(null);
    setGone(false);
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
    const outcome = await setVisibility(recipeId, 'PRIVATE');
    setBusy(false);
    if (outcome.ok) {
      dialog.current?.close();
      onMadePrivate({
        visibility: outcome.value.visibility,
        publishedAt: outcome.value.publishedAt,
      });
    } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
      setGone(true);
    } else {
      setError(outcome.failure.message ?? null);
    }
  }

  return (
    <>
      <button
        ref={trigger}
        type="button"
        className={custom?.className ?? 'button button--secondary'}
        aria-label={custom?.accessibleName}
        onClick={() => {
          if (custom === undefined) {
            open();
          } else {
            custom.onClick(open);
          }
        }}
      >
        {custom?.icon !== undefined && <Icon name={custom.icon} />}
        {custom?.label ?? 'Make private'}
      </button>
      <dialog
        ref={dialog}
        className="confirm-dialog"
        aria-labelledby="make-private-title"
        aria-describedby="make-private-warning make-private-also"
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
        <h2 id="make-private-title">Make this recipe private?</h2>
        <p id="make-private-warning">{MAKE_PRIVATE_WARNING}</p>
        <p id="make-private-also">
          It will also disappear from Explore, and its link will stop working for everyone but you.
        </p>
        {gone && (
          <>
            <p className="notice notice--warning" role="alert">
              This recipe no longer exists.
            </p>
            <p>
              <Link className="nav-link" to="/">
                My Recipes
              </Link>
            </p>
          </>
        )}
        {error !== null && (
          <p className="notice notice--warning" role="alert">
            {error}
          </p>
        )}
        <div className="form__actions">
          <button ref={cancel} type="button" className="button button--secondary" onClick={close}>
            Cancel
          </button>
          {!gone && (
            <button
              type="button"
              className="button button--danger actions__apart"
              disabled={busy}
              onClick={() => void confirm()}
            >
              {busy ? 'Making private…' : 'Make private'}
            </button>
          )}
        </div>
      </dialog>
    </>
  );
}
