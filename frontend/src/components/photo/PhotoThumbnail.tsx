import { useState } from 'react';
import type { RecipePhoto } from './types';
import './photo.css';

/**
 * The 4:3 picture at the top of every recipe card (008 contracts/ui-screens.md `PhotoThumbnail`).
 * Decorative: the card's link already names the recipe. Without a photo, or when the image cannot
 * be loaded (for example the recipe was made private since the list loaded), a plate placeholder.
 */
export function PhotoThumbnail({ photo }: { photo: RecipePhoto | null }) {
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  const showImage = photo !== null && failedUrl !== photo.thumbnailUrl;
  return (
    <div className="photo-thumbnail">
      {showImage ? (
        <img
          className="photo-thumbnail__image"
          src={photo.thumbnailUrl}
          alt=""
          loading="lazy"
          decoding="async"
          onError={() => {
            setFailedUrl(photo.thumbnailUrl);
          }}
        />
      ) : (
        <PhotoPlaceholder />
      )}
    </div>
  );
}

/** A Muted Sage frame with a plate outline in Forest Green; hidden from assistive technology. */
export function PhotoPlaceholder() {
  return (
    <div className="photo-placeholder" data-testid="photo-placeholder" aria-hidden="true">
      <svg viewBox="0 0 64 48" focusable="false">
        <ellipse cx="32" cy="24" rx="20" ry="15" />
        <ellipse cx="32" cy="24" rx="12" ry="8.5" />
      </svg>
    </div>
  );
}
