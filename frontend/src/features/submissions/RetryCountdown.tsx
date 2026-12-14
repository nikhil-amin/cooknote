import { useEffect, useRef, useState } from 'react';

export interface RetryCountdownProps {
  /** Seconds until a retry is allowed, from `retry.availableInSeconds` or `retryAfterSeconds`. */
  seconds: number;
  /** Called once when the countdown reaches zero, to re-read the submission. */
  onElapsed: () => void;
  /** Counts without showing or announcing the seconds, when the page names a time instead. */
  quiet?: boolean;
}

/**
 * "You can retry in N s", counted down each second. Screen readers hear it only when it starts and
 * when retrying becomes possible, not every second (contracts/ui-screens.md). Give it a new `key`
 * to start again.
 */
export function RetryCountdown({ seconds, onElapsed, quiet = false }: RetryCountdownProps) {
  const [initial] = useState(seconds);
  const [remaining, setRemaining] = useState(seconds);
  const [announcement, setAnnouncement] = useState(
    seconds > 0 && !quiet ? `You can retry in ${String(seconds)} seconds.` : '',
  );
  const onElapsedRef = useRef(onElapsed);
  useEffect(() => {
    onElapsedRef.current = onElapsed;
  });

  useEffect(() => {
    if (initial <= 0) {
      return undefined;
    }
    // Counted from a deadline, so a wait of hours stays right in a throttled background tab.
    const deadline = Date.now() + initial * 1_000;
    const timer = setInterval(() => {
      const next = Math.max(0, Math.round((deadline - Date.now()) / 1_000));
      setRemaining(next);
      if (next === 0) {
        clearInterval(timer);
        setAnnouncement('You can retry now.');
        onElapsedRef.current();
      }
    }, 1_000);
    return () => {
      clearInterval(timer);
    };
  }, [initial]);

  return (
    <>
      {remaining > 0 && !quiet && (
        <p className="retry-countdown">You can retry in {String(remaining)} s</p>
      )}
      <p className="visually-hidden" role="status">
        {announcement}
      </p>
    </>
  );
}
