/**
 * Notices when the backend is slow to answer. In production it runs on AWS Lambda with a database that
 * sleeps when idle, so the first request after a quiet spell can take about 10 seconds. A request
 * still waiting after {@link SLOW_AFTER_MS} makes the app "slow" until every slow request has
 * answered, and {@link WakingUpNotice} tells the visitor. Requests aren't changed or repeated.
 */

export const SLOW_AFTER_MS = 3000;

type Listener = () => void;

const listeners = new Set<Listener>();
let slowCount = 0;

/** True while at least one request has waited longer than {@link SLOW_AFTER_MS}. */
export function isSlow(): boolean {
  return slowCount > 0;
}

/** Calls the listener whenever {@link isSlow} may have changed. Returns a function that removes it. */
export function onSlowChange(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function changeBy(amount: number) {
  slowCount += amount;
  listeners.forEach((listener) => {
    listener();
  });
}

/** Waits for the request, counting it as slow once it has taken longer than {@link SLOW_AFTER_MS}. */
export async function trackRequest<T>(request: Promise<T>): Promise<T> {
  const state = { slow: false };
  const timer = setTimeout(() => {
    state.slow = true;
    changeBy(1);
  }, SLOW_AFTER_MS);
  try {
    return await request;
  } finally {
    clearTimeout(timer);
    if (state.slow) {
      changeBy(-1);
    }
  }
}
