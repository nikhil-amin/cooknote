import { useState } from 'react';
import { PhotoPlaceholder } from './PhotoThumbnail';
import type { RecipePhoto } from './types';
import './photo.css';

interface RecipePhotoImageProps {
  photo: RecipePhoto;
  recipeName: string;
}

/**
 * The display version of a recipe's photo on recipe details and the public view. It sits in a 4:3
 * frame that reserves its space before loading and never grows past half the phone screen
 * (research R6); the photo is cropped to fill the frame. A photo that fails to load leaves the
 * placeholder in the same frame.
 */
export function RecipePhotoImage({ photo, recipeName }: RecipePhotoImageProps) {
  const [failed, setFailed] = useState(false);
  return (
    <div className="photo-frame photo-frame--details">
      {failed ? (
        <PhotoPlaceholder />
      ) : (
        <img
          className="recipe-photo"
          src={photo.displayUrl}
          width={photo.width}
          height={photo.height}
          alt={`Photo of ${recipeName}`}
          decoding="async"
          onError={() => {
            setFailed(true);
          }}
        />
      )}
    </div>
  );
}
