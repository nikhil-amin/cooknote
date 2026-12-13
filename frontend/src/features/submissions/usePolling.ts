import { useEffect, useRef } from 'react';

export const FIRST_DELAY_MS = 1_000;
export const BACKOFF_FACTOR = 1.5;
export const MAX_DELAY_MS = 10_000;

/** The wait after `delay`: 1 s, 1.5 s, 2.25 s, … up to 10 s (research R13) or `max`. */
export function nextDelay(delay: number, max: number = MAX_DELAY_MS): number {
  return Math.min(max, delay * BACKOFF_FACTOR);
}

/**
 * Calls `poll` repeatedly while `active` is true, waiting 1 s first and 1.5 times longer each
 * time up to `maxDelay` (10 s). The caller stops polling by passing `active = false` (for example when the
 * status is final). Pauses while the tab is hidden and never calls `poll` after unmount. A
 * change of `restartKey` starts again from 1 s (for example after a retry).
 */
export function usePolling(
  poll: () => Promise<unknown>,
  active: boolean,
  restartKey?: unknown,
  maxDelay: number = MAX_DELAY_MS,
) {
  const pollRef = useRef(poll);
  useEffect(() => {
    pollRef.current = poll;
  });

  useEffect(() => {
    if (!active) {
      return undefined;
    }
    let delay = FIRST_DELAY_MS;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let inFlight = false;
    let stopped = false;

    const schedule = () => {
      if (stopped || inFlight || timer !== undefined || document.hidden) {
        return;
      }
      timer = setTimeout(() => {
        void tick();
      }, delay);
    };

    const tick = async () => {
      timer = undefined;
      inFlight = true;
      try {
        await pollRef.current();
      } finally {
        inFlight = false;
      }
      delay = nextDelay(delay, maxDelay);
      schedule();
    };

    const onVisibilityChange = () => {
      if (document.hidden) {
        clearTimeout(timer);
        timer = undefined;
      } else {
        schedule();
      }
    };

    schedule();
    document.addEventListener('visibilitychange', onVisibilityChange);
    return () => {
      stopped = true;
      clearTimeout(timer);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [active, restartKey, maxDelay]);
}
