import type { ReactNode } from 'react';
import { FoodMark } from '../../components/FoodMark';
import { InfoStrip } from '../../components/InfoStrip';
import type { Ingredient, RecipeContent } from '../submissions/submissionsApi';
import { formatMinutes } from './formatMinutes';
import './recipes.css';

/**
 * The facts, ingredients and steps, the same for the owner and everyone else (005 FR-008), laid
 * out as the recipe page (contracts/screens.md `/recipes/:id`). On desktop the page is two
 * columns: `photo`, the facts strip and the ingredients on the left; `lead`, the steps and `after`
 * on the right. On phones everything is one column in reading order.
 */
export function RecipeBody({
  recipe,
  photo,
  lead,
  after,
}: {
  recipe: RecipeContent & { totalMinutes: number | null };
  /** The photo or the photo section, above the facts. */
  photo?: ReactNode;
  /** Right column, above the steps: visibility, creator, save. */
  lead?: ReactNode;
  /** Right column, below the steps: dates, actions, the way back. */
  after?: ReactNode;
}) {
  return (
    <>
      <div className="recipe-aside">
        {photo}
        <InfoStrip
          className="info-strip--details recipe-facts"
          omitEmpty
          items={[
            {
              label: 'Classification',
              value: <FoodMark classification={recipe.classification} />,
            },
            { label: 'Preparation time', value: formatMinutes(recipe.prepMinutes) },
            { label: 'Cooking time', value: formatMinutes(recipe.cookMinutes) },
            { label: 'Total time', value: formatMinutes(recipe.totalMinutes) },
            { label: 'Servings', value: recipe.servings },
          ]}
        />
        <section className="recipe-section" aria-labelledby="ingredients-title">
          <h2 id="ingredients-title" className="section-title">
            Ingredients
          </h2>
          <ul className="recipe-ingredients" aria-labelledby="ingredients-title">
            {recipe.ingredients.map((item, index) => (
              // The list never changes while shown, so the position is a stable key.
              <li key={index}>
                <IngredientLine item={item} />
              </li>
            ))}
          </ul>
        </section>
      </div>
      <div className="recipe-main">
        {lead}
        <section className="recipe-section" aria-labelledby="steps-title">
          <h2 id="steps-title" className="section-title">
            Steps
          </h2>
          <ol className="recipe-steps" aria-labelledby="steps-title">
            {recipe.steps.map((step, index) => (
              <li key={index}>{step}</li>
            ))}
          </ol>
        </section>
        {after}
      </div>
    </>
  );
}

/** "2 cups rice" with the amount in bold; the text is unchanged. */
function IngredientLine({ item }: { item: Ingredient }) {
  const amount = [item.quantity, item.unit].filter(Boolean).join(' ');
  if (amount === '') {
    return <>{item.name}</>;
  }
  if (!item.name) {
    return <strong>{amount}</strong>;
  }
  return (
    <>
      <strong>{amount}</strong> {item.name}
    </>
  );
}
