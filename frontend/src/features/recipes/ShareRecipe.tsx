import { useEffect, useId, useRef, useState } from 'react';
import './recipes.css';

/**
 * Share a public recipe (005 FR-011, research R13). Copy link is always offered, because desktop
 * browsers also have a share sheet; where copying fails, the link is shown to copy by hand.
 */
export function ShareRecipe({ recipeId, name }: { recipeId: string; name: string }) {
  const link = `${window.location.origin}/recipes/${recipeId}`;
  const [result, setResult] = useState<'none' | 'copied' | 'manual'>('none');
  const field = useRef<HTMLInputElement>(null);
  const id = useId();
  const canShare = typeof navigator.share === 'function';

  useEffect(() => {
    if (result === 'manual') {
      field.current?.focus();
      field.current?.select();
    }
  }, [result]);

  async function copy() {
    try {
      // Throws where there is no clipboard (an insecure page) as well as when refused.
      await navigator.clipboard.writeText(link);
      setResult('copied');
    } catch {
      setResult('manual');
    }
  }

  async function share() {
    try {
      await navigator.share({ title: name, url: link });
    } catch {
      // Cancelling the sheet is not an error, and Copy link is still there.
    }
  }

  return (
    <div className="share" role="group" aria-label="Share this recipe">
      <div className="form__actions">
        <button type="button" className="button button--secondary" onClick={() => void copy()}>
          Copy link
        </button>
        {canShare && (
          <button type="button" className="button button--secondary" onClick={() => void share()}>
            Share…
          </button>
        )}
      </div>
      <p className="share__result" role="status">
        {result === 'copied' ? 'Link copied.' : ''}
      </p>
      {result === 'manual' && (
        <div className="field">
          <label className="field__label" htmlFor={`${id}-link`}>
            Recipe link
          </label>
          <input
            ref={field}
            id={`${id}-link`}
            className="field__input"
            readOnly
            value={link}
            aria-describedby={`${id}-hint`}
          />
          <p id={`${id}-hint`}>Copy the link above.</p>
        </div>
      )}
    </div>
  );
}
