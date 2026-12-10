import { useEffect, useRef, useState } from 'react';

export interface RetryCountdownProps {
  /** Seconds until a retry is allowed, from `retry.availableInSeconds` or `retryAfterSeconds`. */
  seconds: number;
  /** Called once when the countdown reaches zero, to re-read the submission. */
  onElapsed: () => void;
}

/**
 * "You can retry in N s", counted down locally each second. Screen readers hear it only when it
 * starts and when retrying becomes possible, not every second (contracts/ui-screens.md). Give it
 * a new `key` to start again.
 */
export function RetryCountdown({ seconds, onElapsed }: RetryCountdownProps) {
  const [remaining, setRemaining] = useState(seconds);
  const [announcement, setAnnouncement] = useState(
    seconds > 0 ? `You can retry in ${String(seconds)} seconds.` : '',
  );
  const onElapsedRef = useRef(onElapsed);
  useEffect(() => {
    onElapsedRef.current = onElapsed;
  });

  useEffect(() => {
    if (remaining <= 0) {
      return undefined;
    }
    const timer = setTimeout(() => {
      const next = remaining - 1;
      setRemaining(next);
      if (next === 0) {
        setAnnouncement('You can retry now.');
        onElapsedRef.current();
      }
    }, 1_000);
    return () => {
      clearTimeout(timer);
    };
  }, [remaining]);

  return (
    <>
      {remaining > 0 && <p className="retry-countdown">You can retry in {String(remaining)} s</p>}
      <p className="visually-hidden" role="status">
        {announcement}
      </p>
    </>
  );
}
