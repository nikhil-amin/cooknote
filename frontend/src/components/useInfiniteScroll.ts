import { useEffect, useEffectEvent, useState, useSyncExternalStore } from 'react';

/** Phone widths, where scrolling to the end loads more (005 research R12). */
const NARROW = '(max-width: 640px)';

function subscribe(onChange: () => void) {
  if (typeof window.matchMedia !== 'function') {
    return () => undefined;
  }
  const query = window.matchMedia(NARROW);
  query.addEventListener('change', onChange);
  return () => {
    query.removeEventListener('change', onChange);
  };
}

const isNarrow = () => typeof window.matchMedia === 'function' && window.matchMedia(NARROW).matches;

/**
 * Calls `onReach` when the element given to the returned ref scrolls into view, on phone widths
 * only and only while `active`. Pass `active = false` during a load, so loads never overlap, and
 * after a failed one, so it is not retried in a loop.
 */
export function useInfiniteScroll(onReach: () => void, active: boolean) {
  const [sentinel, setSentinel] = useState<Element | null>(null);
  const narrow = useSyncExternalStore(subscribe, isNarrow);
  const reach = useEffectEvent(onReach);

  useEffect(() => {
    if (!active || !narrow || sentinel === null || typeof IntersectionObserver === 'undefined') {
      return;
    }
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) {
        reach();
      }
    });
    observer.observe(sentinel);
    return () => {
      observer.disconnect();
    };
  }, [active, narrow, sentinel]);

  return setSentinel;
}
