import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { Link } from 'react-router';
import { CreatorLink } from '../profile/CreatorLink';
import { ClassificationBadge } from '../recipes/ClassificationBadge';
import type { PublicRecipeSummary } from './exploreApi';
import '../recipes/recipes.css';

/** One public recipe; `exploreSearch` lets the recipe screen come back to this query. */
export function ExploreCard({
  recipe,
  exploreSearch,
}: {
  recipe: PublicRecipeSummary;
  exploreSearch: string;
}) {
  return (
    <li className="recipe-card">
      <PhotoThumbnail photo={recipe.photo} />
      <h2 className="recipe-card__name">
        <Link className="nav-link" to={`/recipes/${recipe.id}`} state={{ exploreSearch }}>
          {recipe.name}
        </Link>
      </h2>
      <ClassificationBadge classification={recipe.classification} />
      <p>
        {recipe.totalMinutes === null
          ? 'Total time not specified'
          : `Total ${String(recipe.totalMinutes)} min`}
      </p>
      <p>
        <CreatorLink username={recipe.creatorUsername} />
      </p>
    </li>
  );
}
