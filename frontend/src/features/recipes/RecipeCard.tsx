import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { Link } from 'react-router';
import { relativeTime } from '../submissions/SubmissionsPage';
import { ClassificationBadge } from './ClassificationBadge';
import type { RecipeSummary } from './recipesApi';

const ABSOLUTE = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' });

/** One recipe in My Recipes; `listSearch` lets the details screen come back to this query. */
export function RecipeCard({ recipe, listSearch }: { recipe: RecipeSummary; listSearch: string }) {
  return (
    <li className="recipe-card">
      <PhotoThumbnail photo={recipe.photo} />
      <h2 className="recipe-card__name">
        <Link className="nav-link" to={`/recipes/${recipe.id}`} state={{ listSearch }}>
          {recipe.name}
        </Link>
      </h2>
      <ClassificationBadge classification={recipe.classification} />
      <p className="recipe-card__visibility">
        {recipe.visibility === 'PUBLIC' ? 'Public' : 'Private'}
      </p>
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
