import { useSyncExternalStore } from 'react';
import { isSlow, onSlowChange } from '../api/slowRequests';

/**
 * Shown while a request has taken longer than three seconds: after a quiet spell the backend and its
 * database take a few seconds to wake up (decision 0026). The page carries on by itself; this only
 * says why it is slow.
 */
export function WakingUpNotice() {
  const slow = useSyncExternalStore(onSlowChange, isSlow, () => false);
  return (
    <div className="waking-up" role="status">
      {slow ? (
        <p className="notice">
          CookNote is waking up after a quiet spell. This takes a few seconds.
        </p>
      ) : null}
    </div>
  );
}
