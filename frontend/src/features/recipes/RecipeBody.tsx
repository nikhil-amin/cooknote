import type { RecipeContent } from '../submissions/submissionsApi';
import { formatMinutes } from './formatMinutes';
import './recipes.css';

/** The facts, ingredients and steps, the same for the owner and everyone else (005 FR-008). */
export function RecipeBody({
  recipe,
}: {
  recipe: RecipeContent & { totalMinutes: number | null };
}) {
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
    </>
  );
}
