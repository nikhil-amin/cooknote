import { Link, useLocation, useParams } from 'react-router';
import { PageShell } from '../../components/PageShell';
import { useNavigationNotice } from '../../components/useNavigationNotice';
import { DeleteRecipeDialog } from './DeleteRecipeDialog';
import { formatMinutes } from './formatMinutes';
import type { Recipe } from './recipesApi';
import { RecipeNotFound } from './RecipeNotFound';
import { useRecipe } from './useRecipe';
import './recipes.css';

const DATE = new Intl.DateTimeFormat('en', { dateStyle: 'long' });

/** The list query the user came from, kept in the navigation state. */
export function listSearchOf(state: unknown): string | undefined {
  const value = (state as { listSearch?: unknown } | null)?.listSearch;
  return typeof value === 'string' && value.startsWith('?') ? value : undefined;
}

/** Recipe details (004 FR-007, FR-008; contracts/ui-screens.md). */
export function RecipeDetailsPage() {
  const { id = '' } = useParams();
  const load = useRecipe(id);
  const saved = useNavigationNotice('saved') === true;
  const listSearch = listSearchOf(useLocation().state);

  return (
    <PageShell title={load.state === 'loaded' ? load.recipe.name : 'Recipe'} wide>
      {load.state === 'loading' && <p role="status">Loading…</p>}
      {load.state === 'not-found' && <RecipeNotFound />}
      {load.state === 'error' && <p className="notice notice--warning">{load.message}</p>}
      {load.state === 'loaded' && (
        <div className="stack">
          {saved && (
            <p className="confirmation" role="status">
              Changes saved.
            </p>
          )}
          <RecipeView recipe={load.recipe} />
          <div className="form__actions">
            <Link
              className="button button--primary button-link"
              to={`/recipes/${load.recipe.id}/edit`}
              state={listSearch === undefined ? null : { listSearch }}
            >
              Edit
            </Link>
            <DeleteRecipeDialog recipeId={load.recipe.id} />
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

function RecipeView({ recipe }: { recipe: Recipe }) {
  return (
    <>
      <dl className="recipe-facts">
        <div>
          <dt>Classification</dt>
          <dd>{recipe.classification === 'VEG' ? 'Veg' : 'Non-veg'}</dd>
        </div>
        <div>
          <dt>Preparation time</dt>
          <dd>{formatMinutes(recipe.prepMinutes)}</dd>
        </div>
        <div>
          <dt>Cooking time</dt>
          <dd>{formatMinutes(recipe.cookMinutes)}</dd>
        </div>
        <div>
          <dt>Total time</dt>
          <dd>{formatMinutes(recipe.totalMinutes)}</dd>
        </div>
        {recipe.servings !== null && (
          <div>
            <dt>Servings</dt>
            <dd>{recipe.servings}</dd>
          </div>
        )}
      </dl>
      <section>
        <h2 id="ingredients-title">Ingredients</h2>
        <ul className="recipe-lines" aria-labelledby="ingredients-title">
          {recipe.ingredients.map((item, index) => (
            // The list never changes while shown, so the position is a stable key.
            <li key={index}>{[item.quantity, item.unit, item.name].filter(Boolean).join(' ')}</li>
          ))}
        </ul>
      </section>
      <section>
        <h2 id="steps-title">Steps</h2>
        <ol className="recipe-lines" aria-labelledby="steps-title">
          {recipe.steps.map((step, index) => (
            <li key={index}>{step}</li>
          ))}
        </ol>
      </section>
      <div className="recipe-dates">
        <p>
          Created <time dateTime={recipe.createdAt}>{DATE.format(new Date(recipe.createdAt))}</time>
        </p>
        <p>
          Last updated{' '}
          <time dateTime={recipe.updatedAt}>{DATE.format(new Date(recipe.updatedAt))}</time>
        </p>
      </div>
    </>
  );
}
