import { useState, type ReactNode } from 'react';
import { FoodMark } from '../../components/FoodMark';
import { Icon } from '../../components/icons/Icon';
import { InfoStrip } from '../../components/InfoStrip';
import type { Ingredient, RecipeContent } from '../submissions/submissionsApi';
import { formatMinutes } from './formatMinutes';
import { canReadAloud, useReadAloud } from './useReadAloud';
import './recipes.css';

/**
 * The facts, ingredients and steps, the same for the owner and everyone else, laid
 * out as the recipe page. On desktop the page is two
 * columns: `photo`, the facts strip and the ingredients on the left; `lead`, the steps and `after`
 * on the right. On phones everything is one column in reading order.
 *
 * Two kitchen helpers sit on top (decision 0025; voice and cooking aids need the owner's OK
 * under docs/product.md): the ingredients are a checklist to tick off while gathering them,
 * and the steps can be read aloud by the browser's own voice, the step being read marked with
 * a highlighter. Neither is saved: they reset when the page is opened again.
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
  const [ready, setReady] = useState<ReadonlySet<number>>(() => new Set());
  const readAloud = useReadAloud(recipe.steps);
  const total = recipe.ingredients.length;

  function toggle(index: number) {
    setReady((previous) => {
      const next = new Set(previous);
      if (!next.delete(index)) {
        next.add(index);
      }
      return next;
    });
  }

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
                {/* The label names the checkbox with the ingredient itself. */}
                <label className="ingredient-check">
                  <input
                    type="checkbox"
                    className="ingredient-check__box"
                    checked={ready.has(index)}
                    onChange={() => {
                      toggle(index);
                    }}
                  />
                  <span className="ingredient-check__text">
                    <IngredientLine item={item} />
                  </span>
                </label>
              </li>
            ))}
          </ul>
          {total > 0 && (
            <p className="recipe-ready" aria-live="polite">
              {ready.size === total
                ? `All ${String(total)} ready. Time to cook.`
                : `${String(ready.size)} of ${String(total)} ready`}
            </p>
          )}
        </section>
      </div>
      <div className="recipe-main">
        {lead}
        <section className="recipe-section" aria-labelledby="steps-title">
          <div className="recipe-section__head">
            <h2 id="steps-title" className="section-title">
              Steps
            </h2>
            {canReadAloud() && recipe.steps.length > 0 && (
              <button
                type="button"
                className="button button--quiet read-aloud"
                onClick={readAloud.reading ? readAloud.stop : readAloud.start}
              >
                <Icon name={readAloud.reading ? 'stop' : 'speaker'} />
                {readAloud.reading ? 'Stop reading' : 'Read aloud'}
              </button>
            )}
          </div>
          <ol className="recipe-steps" aria-labelledby="steps-title">
            {recipe.steps.map((step, index) => (
              <li
                key={index}
                className={readAloud.current === index ? 'is-reading' : undefined}
                aria-current={readAloud.current === index ? 'step' : undefined}
              >
                <span className="recipe-steps__text">{step}</span>
              </li>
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
