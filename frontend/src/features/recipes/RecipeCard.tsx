import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { Link } from 'react-router';
import { ClassificationBadge } from './ClassificationBadge';
import type { RecipeSummary, RecipeVisibility } from './recipesApi';
import { relativeTime } from './relativeTime';
import { VisibilitySwitch } from './VisibilitySwitch';

const ABSOLUTE = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' });

/** One recipe in My Recipes; `listSearch` lets the details screen come back to this query. */
export function RecipeCard({
  recipe,
  listSearch,
  onVisibilityChange,
}: {
  recipe: RecipeSummary;
  listSearch: string;
  onVisibilityChange: (visibility: RecipeVisibility) => void;
}) {
  return (
    <li className="recipe-card">
      <PhotoThumbnail photo={recipe.photo} />
      <h2 className="recipe-card__name">
        <Link className="nav-link" to={`/recipes/${recipe.id}`} state={{ listSearch }}>
          {recipe.name}
        </Link>
      </h2>
      <ClassificationBadge classification={recipe.classification} />
      <VisibilitySwitch
        recipeId={recipe.id}
        name={recipe.name}
        visibility={recipe.visibility}
        onChange={onVisibilityChange}
      />
      <p>
        {recipe.totalMinutes === null
          ? 'Total time not specified'
          : `Total ${String(recipe.totalMinutes)} min`}
      </p>
      <p>
        Updated{' '}
        <time dateTime={recipe.updatedAt} title={ABSOLUTE.format(new Date(recipe.updatedAt))}>
          {relativeTime(recipe.updatedAt)}
        </time>
      </p>
    </li>
  );
}
