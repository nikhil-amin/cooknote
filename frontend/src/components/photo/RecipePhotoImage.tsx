import type { RecipePhoto } from './types';
import './photo.css';

interface RecipePhotoImageProps {
  photo: RecipePhoto;
  recipeName: string;
}

/**
 * The display version of a recipe's photo on recipe details and the public view
 * (contracts/ui-screens.md). Width and height reserve the space, so the page does not jump while
 * it loads.
 */
export function RecipePhotoImage({ photo, recipeName }: RecipePhotoImageProps) {
  return (
    <img
      className="recipe-photo"
      src={photo.displayUrl}
      width={photo.width}
      height={photo.height}
      alt={`Photo of ${recipeName}`}
      decoding="async"
    />
  );
}
