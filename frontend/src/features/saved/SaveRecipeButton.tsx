import { useEffect, useState } from 'react';
import { Icon } from '../../components/icons/Icon';
import { Link } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { getSavedState, removeSaved, saveRecipe } from './savedApi';
import './saved.css';

interface Props {
  recipeId: string;
  name: string;
  /** The recipe turned out to be gone: made private or deleted. */
  onUnavailable: () => void;
}

/**
 * Saves another user's public recipe, or removes it from Saved (006 FR-005; contracts/ui-screens.md
 * "Public recipe view"). A visitor is asked to log in first.
 */
export function SaveRecipeButton(props: Props) {
  const auth = useAuth();

  // Saving belongs to users; an administrator is offered nothing (009 research R4).
  if (auth.role === 'ADMIN') {
    return null;
  }
  if (auth.status !== 'signed-in') {
    const returnTo = new URLSearchParams({ returnTo: `/recipes/${props.recipeId}` });
    return (
      <div className="form__actions">
        <Link className="button button--primary button-link" to={`/login?${returnTo.toString()}`}>
          Log in to save
        </Link>
      </div>
    );
  }
  return <SaveToggle key={props.recipeId} {...props} />;
}

type Status =
  | { state: 'checking' }
  | { state: 'unknown'; message: string }
  | { state: 'known'; saved: boolean };

function SaveToggle({ recipeId, name, onUnavailable }: Props) {
  const [status, setStatus] = useState<Status>({ state: 'checking' });
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  // What the last press did, for the status message.
  const [done, setDone] = useState<'saved' | 'removed' | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    void getSavedState(recipeId).then((outcome) => {
      if (cancelled) {
        return;
      }
      setStatus(
        outcome.ok
          ? { state: 'known', saved: outcome.value.saved }
          : { state: 'unknown', message: outcome.failure.message ?? '' },
      );
    });
    return () => {
      cancelled = true;
    };
  }, [recipeId, attempt]);

  async function toggle(saved: boolean) {
    if (busy) {
      return;
    }
    setBusy(true);
    setDone(null);
    setError(null);
    const outcome = saved ? await removeSaved(recipeId) : await saveRecipe(recipeId);
    setBusy(false);
    if (outcome.ok) {
      setStatus({ state: 'known', saved: !saved });
      setDone(saved ? 'removed' : 'saved');
    } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
      onUnavailable();
    } else {
      setError(outcome.failure.message ?? '');
    }
  }

  if (status.state === 'checking') {
    return (
      <div className="form__actions">
        <button type="button" className="button button--secondary" disabled>
          Checking…
        </button>
      </div>
    );
  }
  if (status.state === 'unknown') {
    return (
      <div className="save-recipe">
        <p className="notice notice--warning">{status.message}</p>
        <div className="form__actions">
          <button
            type="button"
            className="button button--secondary"
            onClick={() => {
              setStatus({ state: 'checking' });
              setAttempt((value) => value + 1);
            }}
          >
            Try again
          </button>
        </div>
      </div>
    );
  }

  const { saved } = status;
  return (
    <div className="save-recipe">
      <div className="form__actions">
        {saved && <strong>Saved</strong>}
        {/* One button, aria-disabled while busy, so focus stays on it. */}
        <button
          type="button"
          className={`button ${saved ? 'button--secondary' : 'button--primary'}`}
          aria-label={saved ? undefined : `Save ${name}`}
          aria-disabled={busy ? true : undefined}
          onClick={() => void toggle(saved)}
        >
          <Icon name="bookmark" />
          {saved ? 'Remove from Saved' : 'Save'}
        </button>
      </div>
      <p className={done === null ? 'visually-hidden' : 'confirmation'} role="status">
        {done === 'saved' && (
          <>
            Saved. Find it in{' '}
            <Link className="save-recipe__link" to="/saved">
              Saved
            </Link>
            .
          </>
        )}
        {done === 'removed' && 'Removed from Saved.'}
      </p>
      {error !== null && (
        <p className="notice notice--warning" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
