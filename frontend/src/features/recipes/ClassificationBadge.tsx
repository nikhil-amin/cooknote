import type { Classification } from '../submissions/submissionsApi';

/** Veg or Non-veg in words, with a shape that differs too, so colour is never the only signal. */
export function ClassificationBadge({ classification }: { classification: Classification }) {
  const veg = classification === 'VEG';
  return (
    <span className={veg ? 'badge' : 'badge badge--non-veg'}>
      <span aria-hidden="true">{veg ? '●' : '▲'}</span>
      <span>{veg ? 'Veg' : 'Non-veg'}</span>
    </span>
  );
}
