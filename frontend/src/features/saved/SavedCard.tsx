import { Icon } from '../../components/icons/Icon';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { PublicPacketCard } from '../explore/PublicPacketCard';
import { FROM_SAVED } from './fromSaved';
import './saved.css';

/** One saved recipe, with its way out of Saved (006 FR-004, FR-007). */
export function SavedCard({
  recipe,
  busy,
  error,
  onRemove,
}: {
  recipe: PublicRecipeSummary;
  /** A removal is in progress. */
  busy: boolean;
  /** Why the last removal failed. */
  error?: string;
  onRemove: () => void;
}) {
  return (
    <PublicPacketCard
      recipe={recipe}
      state={FROM_SAVED}
      dataRecipeId={recipe.id}
      footer={
        <>
          {error !== undefined && (
            <p className="notice notice--warning saved-card__error" role="alert">
              {error}
            </p>
          )}
          {/* aria-disabled, not disabled, so focus stays here while removing. */}
          <button
            type="button"
            className="button button--quiet saved-card__remove"
            aria-label={`Remove from Saved: ${recipe.name}`}
            aria-disabled={busy ? true : undefined}
            onClick={() => {
              if (!busy) {
                onRemove();
              }
            }}
          >
            <Icon name="bookmark" />
            Remove from Saved
          </button>
        </>
      }
    />
  );
}
