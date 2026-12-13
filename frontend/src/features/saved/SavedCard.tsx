import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { Link } from 'react-router';
import type { PublicRecipeSummary } from '../explore/exploreApi';
import { CreatorLink } from '../profile/CreatorLink';
import { ClassificationBadge } from '../recipes/ClassificationBadge';
import { FROM_SAVED } from './fromSaved';
import '../recipes/recipes.css';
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
    <li className="recipe-card" data-recipe-id={recipe.id}>
      <PhotoThumbnail photo={recipe.photo} />
      <h2 className="recipe-card__name">
        <Link className="nav-link" to={`/recipes/${recipe.id}`} state={FROM_SAVED}>
          {recipe.name}
        </Link>
      </h2>
      <ClassificationBadge classification={recipe.classification} />
      <p>
        {recipe.totalMinutes === null
          ? 'Total time not specified'
          : `Total ${String(recipe.totalMinutes)} min`}
      </p>
      <p>
        <CreatorLink username={recipe.creatorUsername} />
      </p>
      {error !== undefined && (
        <p className="notice notice--warning saved-card__error" role="alert">
          {error}
        </p>
      )}
      {/* aria-disabled, not disabled, so focus stays here while removing. */}
      <button
        type="button"
        className="button button--secondary"
        aria-label={`Remove from Saved: ${recipe.name}`}
        aria-disabled={busy ? true : undefined}
        onClick={() => {
          if (!busy) {
            onRemove();
          }
        }}
      >
        Remove from Saved
      </button>
    </li>
  );
}
