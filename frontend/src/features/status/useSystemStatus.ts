import { useCallback, useEffect, useState } from 'react';
import { getJson } from '../../api/client';

export type ComponentState = 'UP' | 'DOWN';

/** Body of GET /api/v1/status (contracts/status-api.md). */
export interface SystemStatus {
  status: 'UP' | 'DEGRADED';
  components: { backend: ComponentState; database: ComponentState };
  checkedAt: string;
}

export type StatusState =
  | { kind: 'loading' }
  | { kind: 'reported'; status: SystemStatus }
  | { kind: 'unreachable' };

export const STATUS_PATH = '/api/v1/status';
export const POLL_INTERVAL_MS = 10_000;

/** Polls the status endpoint every 10 s while the page is visible. */
export function useSystemStatus(): StatusState {
  const [state, setState] = useState<StatusState>({ kind: 'loading' });

  const check = useCallback(async (isCurrent: () => boolean) => {
    const result = await getJson<SystemStatus>(STATUS_PATH);
    if (!isCurrent()) {
      return;
    }
    if (
      result.kind === 'response' &&
      (result.status === 200 || result.status === 503) &&
      isSystemStatus(result.body)
    ) {
      setState({ kind: 'reported', status: result.body });
    } else {
      setState({ kind: 'unreachable' });
    }
  }, []);

  useEffect(() => {
    let active = true;
    let timer: ReturnType<typeof setInterval> | undefined;
    const isCurrent = () => active;

    const start = () => {
      stop();
      void check(isCurrent);
      timer = setInterval(() => void check(isCurrent), POLL_INTERVAL_MS);
    };
    const stop = () => {
      if (timer !== undefined) {
        clearInterval(timer);
        timer = undefined;
      }
    };
    const onVisibilityChange = () => {
      if (document.visibilityState === 'visible') {
        start();
      } else {
        stop();
      }
    };

    if (document.visibilityState === 'visible') {
      start();
    }
    document.addEventListener('visibilitychange', onVisibilityChange);

    return () => {
      active = false;
      stop();
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [check]);

  return state;
}

function isComponentState(value: unknown): value is ComponentState {
  return value === 'UP' || value === 'DOWN';
}

function isSystemStatus(value: unknown): value is SystemStatus {
  if (typeof value !== 'object' || value === null) {
    return false;
  }
  const candidate = value as Record<string, unknown>;
  const components = candidate.components as Record<string, unknown> | null | undefined;
  return (
    (candidate.status === 'UP' || candidate.status === 'DEGRADED') &&
    typeof candidate.checkedAt === 'string' &&
    typeof components === 'object' &&
    components !== null &&
    isComponentState(components.backend) &&
    isComponentState(components.database)
  );
}
