import type { Classification } from '../features/submissions/submissionsApi';

/**
 * Veg or Non-veg as the square food mark: a dot for Veg, a triangle for Non-veg, so the shape
 * differs as well as the colour (FR-013). The word is shown beside it, or kept for assistive
 * technology where the mark sits on a photo.
 */
export function FoodMark({
  classification,
  withLabel = true,
}: {
  classification: Classification;
  withLabel?: boolean;
}) {
  const veg = classification === 'VEG';
  return (
    <span className={veg ? 'food-mark food-mark--veg' : 'food-mark food-mark--non-veg'}>
      <span className="food-mark__symbol" data-shape={veg ? 'dot' : 'triangle'} aria-hidden="true">
        <span className="food-mark__inner" />
      </span>
      <span className={withLabel ? 'food-mark__word' : 'visually-hidden'}>
        {veg ? 'Veg' : 'Non-veg'}
      </span>
    </span>
  );
}

/** The mark alone, for places that already say Veg or Non-veg in words (the filter chips). */
export function FoodSymbol({ classification }: { classification: Classification }) {
  const veg = classification === 'VEG';
  return (
    <span className={veg ? 'food-mark food-mark--veg' : 'food-mark food-mark--non-veg'}>
      <span className="food-mark__symbol" data-shape={veg ? 'dot' : 'triangle'} aria-hidden="true">
        <span className="food-mark__inner" />
      </span>
    </span>
  );
}
