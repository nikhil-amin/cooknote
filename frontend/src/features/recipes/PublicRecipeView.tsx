import { Link, useLocation } from 'react-router';
import { PageShell } from '../../components/PageShell';
import type { PublicRecipe } from '../explore/exploreApi';
import { formatDate } from './formatDate';
import { RecipeBody } from './RecipeBody';
import { ShareRecipe } from './ShareRecipe';
import './recipes.css';

/** The Explore query the visitor came from, kept in the navigation state (005 FR-019). */
function exploreSearchOf(state: unknown): string {
  const value = (state as { exploreSearch?: unknown } | null)?.exploreSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : '';
}

/** A public recipe, read-only (005 FR-008; contracts/ui-screens.md "Public recipe view"). */
export function PublicRecipeView({ recipe }: { recipe: PublicRecipe }) {
  const exploreSearch = exploreSearchOf(useLocation().state);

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
        <RecipeBody recipe={recipe} />
        <ShareRecipe recipeId={recipe.id} name={recipe.name} />
        <p>
          <Link className="nav-link" to={`/explore${exploreSearch}`}>
            Back to Explore
          </Link>
        </p>
      </div>
    </PageShell>
  );
}
