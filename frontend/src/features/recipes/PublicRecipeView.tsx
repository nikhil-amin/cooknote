import { useState } from 'react';
import { Link, useLocation } from 'react-router';
import { PageShell } from '../../components/PageShell';
import type { PublicRecipe } from '../explore/exploreApi';
import { openedFromSaved } from '../saved/fromSaved';
import { SaveRecipeButton } from '../saved/SaveRecipeButton';
import { formatDate } from './formatDate';
import { RecipeBody } from './RecipeBody';
import { RecipeUnavailable } from './RecipeUnavailable';
import { ShareRecipe } from './ShareRecipe';
import './recipes.css';

/** The Explore query the visitor came from, kept in the navigation state (005 FR-019). */
function exploreSearchOf(state: unknown): string {
  const value = (state as { exploreSearch?: unknown } | null)?.exploreSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : '';
}

/**
 * A public recipe, read-only (005 FR-008; contracts/ui-screens.md "Public recipe view"), which
 * others can save (006 FR-005).
 */
export function PublicRecipeView({ recipe }: { recipe: PublicRecipe }) {
  const state: unknown = useLocation().state;
  const exploreSearch = exploreSearchOf(state);
  const fromSaved = openedFromSaved(state);
  // Set when saving finds the recipe has been made private or deleted since it was shown.
  const [unavailable, setUnavailable] = useState(false);

  if (unavailable) {
    return <RecipeUnavailable />;
  }

  return (
    <PageShell title={recipe.name} wide>
      <div className="stack">
        <div>
          <p className="recipe-creator">
            by <strong>{recipe.creatorUsername}</strong>
          </p>
          <p className="recipe-dates">
            Published <time dateTime={recipe.publishedAt}>{formatDate(recipe.publishedAt)}</time>
          </p>
        </div>
        <SaveRecipeButton
          recipeId={recipe.id}
          name={recipe.name}
          onUnavailable={() => {
            setUnavailable(true);
          }}
        />
        <RecipeBody recipe={recipe} />
        <ShareRecipe recipeId={recipe.id} name={recipe.name} />
        <p>
          <Link className="nav-link" to={fromSaved ? '/saved' : `/explore${exploreSearch}`}>
            {fromSaved ? 'Back to Saved' : 'Back to Explore'}
          </Link>
        </p>
      </div>
    </PageShell>
  );
}
