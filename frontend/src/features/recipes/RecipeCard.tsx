import { useState } from 'react';
import { Link } from 'react-router';
import { FoodMark } from '../../components/FoodMark';
import { InfoStrip } from '../../components/InfoStrip';
import { SaltShower } from '../../components/SaltShower';
import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { StateBadge } from '../../components/StateBadge';
import type { RecipeSummary, RecipeVisibility } from './recipesApi';
import { relativeTime } from './relativeTime';
import { VisibilitySwitch } from './VisibilitySwitch';

const ABSOLUTE = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' });

/** "30 min", or null when the recipe gives no total time (the strip then says "Not given"). */
export function cardTotal(totalMinutes: number | null): string | null {
  return totalMinutes === null ? null : `${String(totalMinutes)} min`;
}

/**
 * One recipe in My Recipes as an index card: the picture window
 * with the food mark, the handwritten title, the ruled strip and the Public/Private switch.
 * Publishing it sprinkles salt over the card and stamps it Public (decision 0025). `listSearch`
 * lets the details screen come back to this query.
 */
export function RecipeCard({
  recipe,
  listSearch,
  onVisibilityChange,
}: {
  recipe: RecipeSummary;
  listSearch: string;
  onVisibilityChange: (visibility: RecipeVisibility) => void;
}) {
  // Counts publishes, so publishing again after making private plays the moment again.
  const [salted, setSalted] = useState(0);
  return (
    <li className="recipe-card">
      <div className="packet__window">
        <PhotoThumbnail photo={recipe.photo} seed={recipe.id} />
        <span className="packet__tag">
          <FoodMark classification={recipe.classification} withLabel={false} />
        </span>
        {/* Said in words by the switch below; this is the shelf-glance version. */}
        {recipe.visibility === 'PUBLIC' && (
          <span className="packet__flag" aria-hidden="true">
            <StateBadge state="PUBLIC" />
          </span>
        )}
      </div>
      <div className="packet__body">
        <h2 className="recipe-card__name">
          <Link className="packet__link" to={`/recipes/${recipe.id}`} state={{ listSearch }}>
            {recipe.name}
          </Link>
        </h2>
        <InfoStrip
          items={[
            { label: 'Total', value: cardTotal(recipe.totalMinutes) },
            {
              label: 'Updated',
              value: (
                <time
                  dateTime={recipe.updatedAt}
                  title={ABSOLUTE.format(new Date(recipe.updatedAt))}
                >
                  {relativeTime(recipe.updatedAt)}
                </time>
              ),
            },
          ]}
        />
      </div>
      <div className="packet__footer">
        <VisibilitySwitch
          recipeId={recipe.id}
          name={recipe.name}
          visibility={recipe.visibility}
          onChange={(visibility) => {
            if (visibility === 'PUBLIC' && recipe.visibility === 'PRIVATE') {
              setSalted((count) => count + 1);
            }
            onVisibilityChange(visibility);
          }}
        />
      </div>
      {salted > 0 && (
        <SaltShower
          key={salted}
          onDone={() => {
            setSalted(0);
          }}
        />
      )}
    </li>
  );
}
