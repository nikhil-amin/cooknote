import { type ReactNode, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router';
import { PageShell } from '../../components/PageShell';
import { useNavigationNotice } from '../../components/useNavigationNotice';
import { DeleteRecipeDialog } from './DeleteRecipeDialog';
import { formatDate } from './formatDate';
import { PhotoSection, type PhotoUpdate } from './PhotoSection';
import { RecipeBody } from './RecipeBody';
import type { Recipe, VisibilityState } from './recipesApi';
import { useRecipe } from './useRecipe';
import { VisibilitySection } from './VisibilitySection';
import './recipes.css';

/** The list query the user came from, kept in the navigation state. */
export function listSearchOf(state: unknown): string | undefined {
  const value = (state as { listSearch?: unknown } | null)?.listSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : undefined;
}

/**
 * The owner's recipe details (004 FR-007, FR-008; 005 FR-005, FR-007). `notFound` is shown when
 * the signed-in user has no recipe with this ID.
 */
export function RecipeDetailsPage({ notFound }: { notFound: ReactNode }) {
  const { id = '' } = useParams();
  const load = useRecipe(id);
  const saved = useNavigationNotice('saved') === true;
  const listSearch = listSearchOf(useLocation().state);
  // What this screen has changed since the recipe was loaded.
  const [visibility, setVisibility] = useState<VisibilityState | null>(null);
  const [photo, setPhoto] = useState<PhotoUpdate | null>(null);

  if (load.state === 'not-found') {
    return notFound;
  }
  const recipe = load.state === 'loaded' ? { ...load.recipe, ...visibility, ...photo } : null;

  return (
    <PageShell title={recipe?.name ?? 'Recipe'} wide>
      {load.state === 'loading' && <p role="status">Loading…</p>}
      {load.state === 'error' && <p className="notice notice--warning">{load.message}</p>}
      {recipe !== null && (
        <div className="stack">
          {saved && (
            <p className="confirmation" role="status">
              Changes saved.
            </p>
          )}
          <PhotoSection
            recipe={recipe}
            onChange={(update) => {
              setPhoto((current) => ({ ...current, ...update }));
            }}
          />
          <RecipeBody recipe={recipe} />
          <RecipeDates recipe={recipe} />
          <VisibilitySection recipe={recipe} onChange={setVisibility} />
          <div className="form__actions">
            <Link
              className="button button--primary button-link"
              to={`/recipes/${recipe.id}/edit`}
              state={listSearch === undefined ? null : { listSearch }}
            >
              Edit
            </Link>
            <DeleteRecipeDialog recipeId={recipe.id} />
          </div>
          <p>
            <Link className="nav-link" to={`/${listSearch ?? ''}`}>
              Back to My Recipes
            </Link>
          </p>
        </div>
      )}
    </PageShell>
  );
}

function RecipeDates({ recipe }: { recipe: Recipe }) {
  return (
    <div className="recipe-dates">
      <p>
        Created <time dateTime={recipe.createdAt}>{formatDate(recipe.createdAt)}</time>
      </p>
      <p>
        Last updated <time dateTime={recipe.updatedAt}>{formatDate(recipe.updatedAt)}</time>
      </p>
      {recipe.publishedAt !== null && (
        <p>
          Published <time dateTime={recipe.publishedAt}>{formatDate(recipe.publishedAt)}</time>
        </p>
      )}
    </div>
  );
}
