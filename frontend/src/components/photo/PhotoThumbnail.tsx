import { useState } from 'react';
import type { RecipePhoto } from './types';
import './photo.css';

/**
 * The 4:3 picture at the top of every recipe card.
 * Decorative: the card's link already names the recipe. Without a photo, or when the image cannot
 * be loaded (for example the recipe was made private since the list loaded), a spice-tinted cover
 * picked from `seed` (the recipe id), so a shelf of recipes without photos still looks varied.
 */
export function PhotoThumbnail({
  photo,
  seed,
}: {
  photo: RecipePhoto | null;
  /**
   * Picks the cover tint when there is no photo. Required, so every caller passes the recipe (or
   * entry) id and the same recipe gets the same colour on every screen.
   */
  seed: string;
}) {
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
        <PhotoPlaceholder seed={seed} />
      )}
    </div>
  );
}

/** How many spice tints there are (`--color-cover-1` to `--color-cover-6` in tokens.css). */
export const COVER_TINTS = 6;

/** A stable tint number, 1 to COVER_TINTS, for a recipe id; the same id always gets the same tint. */
export function coverTint(seed: string): number {
  let hash = 0;
  for (const char of seed) {
    hash = (hash * 31 + (char.codePointAt(0) ?? 0)) % 1_000_003;
  }
  return (hash % COVER_TINTS) + 1;
}

/**
 * The cover of a recipe with no photo: a spice-tinted frame with a hand-drawn bowl and steam
 * rising from it (decision 0025). Decorative and hidden from assistive technology; the steam
 * stops under reduced motion like every other animation.
 */
export function PhotoPlaceholder({ seed }: { seed: string }) {
  return (
    <div
      className={`photo-placeholder photo-placeholder--tint-${String(coverTint(seed))}`}
      data-testid="photo-placeholder"
      aria-hidden="true"
    >
      <svg viewBox="0 0 64 48" focusable="false">
        <path className="photo-placeholder__steam" d="M26 18c-4-5 4-8 0-14" />
        <path
          className="photo-placeholder__steam photo-placeholder__steam--late"
          d="M38 18c-4-5 4-8 0-14"
        />
        <path className="photo-placeholder__bowl" d="M12 26h40a20 16 0 0 1-40 0z" />
        <path d="M8 26h48" />
      </svg>
    </div>
  );
}
