import { useEffect, useEffectEvent } from 'react';

/** How long the whole moment lasts; matches the delays in the `.salt-shower` styles. */
export const SALT_SHOWER_MS = 2400;

/** How many grains fall. */
const GRAINS = 28;

/** Spreads grains under the shaker and gives each its own drift, size and start. */
const grains = Array.from({ length: GRAINS }, (_, index) => ({
  left: 44 + ((index * 7) % 22),
  drift: ((index * 29) % 70) - 35,
  size: 2 + (index % 3),
  delay: 250 + ((index * 37) % 90) * 10,
}));

function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}

/**
 * The "salt bae" moment when a recipe is published (decision 0025): a shaker tips over the card,
 * salt falls and piles up, then a PUBLIC stamp thumps down. It covers its positioned parent, never
 * takes clicks or focus and is hidden from assistive technology, because the change itself is
 * already announced in words by the control that made it. `onDone` runs when it has finished, or
 * at once when the visitor prefers reduced motion (then nothing is drawn).
 */
export function SaltShower({ onDone }: { onDone: () => void }) {
  const reduced = prefersReducedMotion();
  // An effect event, so a new `onDone` on each render does not restart the timer.
  const finish = useEffectEvent(onDone);
  useEffect(() => {
    const timer = window.setTimeout(finish, reduced ? 0 : SALT_SHOWER_MS);
    return () => {
      window.clearTimeout(timer);
    };
  }, [reduced]);

  if (reduced) {
    return null;
  }
  return (
    <div className="salt-shower" data-testid="salt-shower" aria-hidden="true">
      <svg className="salt-shower__shaker" viewBox="0 0 34 44" focusable="false">
        <rect x="7" y="12" width="20" height="28" rx="6" className="salt-shower__jar" />
        <path d="M9 12a8 8 0 0 1 16 0z" className="salt-shower__cap" />
        <circle cx="14" cy="8" r="1" />
        <circle cx="20" cy="8" r="1" />
      </svg>
      {grains.map((grain, index) => (
        <span
          key={index}
          className="salt-shower__grain"
          style={{
            left: `${String(grain.left)}%`,
            width: `${String(grain.size)}px`,
            height: `${String(grain.size)}px`,
            animationDelay: `${String(grain.delay)}ms`,
            ['--drift' as string]: `${String(grain.drift)}px`,
          }}
        />
      ))}
      <span className="salt-shower__ring" />
      <span className="salt-shower__stamp">Public</span>
    </div>
  );
}
