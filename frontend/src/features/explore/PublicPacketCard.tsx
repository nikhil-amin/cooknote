import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { FoodMark } from '../../components/FoodMark';
import { InfoStrip, type InfoItem } from '../../components/InfoStrip';
import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { CreatorLink } from '../profile/CreatorLink';
import { cardTotal } from '../recipes/RecipeCard';
import type { PublicRecipeSummary } from './exploreApi';
import '../recipes/recipes.css';

/**
 * Another cook's public recipe as a seed packet (011 FR-008, design-system §3 Packet card), shared
 * by Explore, Saved and profiles: the picture window with the food mark, the title and a strip with
 * the total time and, unless on the creator's own profile, who made it. `state` tells the recipe
 * screen where it was opened from; `footer` holds a card action such as Remove from Saved.
 */
export function PublicPacketCard({
  recipe,
  state,
  showCreator = true,
  footer,
  dataRecipeId,
}: {
  recipe: PublicRecipeSummary;
  state: unknown;
  showCreator?: boolean;
  footer?: ReactNode;
  dataRecipeId?: string;
}) {
  const items: InfoItem[] = [{ label: 'Total', value: cardTotal(recipe.totalMinutes) }];
  if (showCreator) {
    items.push({
      label: 'by',
      value: <CreatorLink username={recipe.creatorUsername} withBy={false} />,
    });
  }
  return (
    <li className="recipe-card" data-recipe-id={dataRecipeId}>
      <div className="packet__window">
        <PhotoThumbnail photo={recipe.photo} />
        <span className="packet__tag">
          <FoodMark classification={recipe.classification} withLabel={false} />
        </span>
      </div>
      <div className="packet__body">
        <h2 className="recipe-card__name">
          <Link className="packet__link" to={`/recipes/${recipe.id}`} state={state}>
            {recipe.name}
          </Link>
        </h2>
        <InfoStrip items={items} />
      </div>
      {footer !== undefined && <div className="packet__footer">{footer}</div>}
    </li>
  );
}
