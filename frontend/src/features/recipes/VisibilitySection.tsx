import { useEffect, useRef, useState } from 'react';
import { Icon } from '../../components/icons/Icon';
import { SaltShower } from '../../components/SaltShower';
import { formatDate } from './formatDate';
import { MakePrivateDialog } from './MakePrivateDialog';
import { type Recipe, setVisibility, type VisibilityState } from './recipesApi';
import { ShareRecipe } from './ShareRecipe';
import './recipes.css';

const NOW_PUBLIC =
  'This recipe is now public. Anyone with the link can see it, and it appears in Explore.';

/** Who can see the owner's recipe, and the way to change that. */
export function VisibilitySection({
  recipe,
  onChange,
}: {
  recipe: Recipe;
  onChange: (change: VisibilityState) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [error, setError] = useState<string | null>(null);
  const statusLine = useRef<HTMLParagraphElement>(null);
  // Set when this screen made the recipe public: plays the salt moment once (decision 0025).
  const [salting, setSalting] = useState(false);
  const isPublic = recipe.visibility === 'PUBLIC';

  // The button that was used is replaced, so focus moves to the line that says what changed.
  useEffect(() => {
    if (message !== '') {
      statusLine.current?.focus();
    }
  }, [message]);

  async function makePublic() {
    setBusy(true);
    setError(null);
    setMessage('');
    const outcome = await setVisibility(recipe.id, 'PUBLIC');
    setBusy(false);
    if (!outcome.ok) {
      setError(
        outcome.failure.code === 'RECIPE_NOT_FOUND'
          ? 'This recipe no longer exists.'
          : (outcome.failure.message ?? null),
      );
      return;
    }
    onChange({ visibility: outcome.value.visibility, publishedAt: outcome.value.publishedAt });
    setMessage(NOW_PUBLIC);
    setSalting(true);
  }

  return (
    <section className="visibility" aria-labelledby="visibility-title">
      <h2 id="visibility-title" className="section-title">
        Visibility
      </h2>
      <p
        ref={statusLine}
        tabIndex={-1}
        className="visibility__status"
        data-testid="visibility-status"
      >
        <Icon name={isPublic ? 'globe' : 'lock'} />
        <span>
          {isPublic && recipe.publishedAt !== null ? (
            <>
              <strong>Public</strong> — published{' '}
              <time dateTime={recipe.publishedAt}>{formatDate(recipe.publishedAt)}</time>. Anyone
              with the link can see it, and it appears in Explore.
            </>
          ) : (
            <>
              <strong>Private</strong> — only you can see this recipe.
            </>
          )}
        </span>
      </p>
      <p className={message === '' ? 'visually-hidden' : 'confirmation'} role="status">
        {message}
      </p>
      {error !== null && (
        <p className="notice notice--warning" role="alert">
          {error}
        </p>
      )}
      <div className="form__actions">
        {isPublic ? (
          <MakePrivateDialog
            recipeId={recipe.id}
            onMadePrivate={(change) => {
              setError(null);
              onChange(change);
              setMessage('This recipe is now private.');
            }}
          />
        ) : (
          <button
            type="button"
            className="button button--secondary"
            disabled={busy}
            onClick={() => void makePublic()}
          >
            {busy ? 'Making public…' : 'Make public'}
          </button>
        )}
      </div>
      {isPublic && <ShareRecipe recipeId={recipe.id} name={recipe.name} />}
      {salting && (
        <SaltShower
          onDone={() => {
            setSalting(false);
          }}
        />
      )}
    </section>
  );
}
