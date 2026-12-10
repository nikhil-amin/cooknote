import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router';

/**
 * Reads a one-time value that the previous screen put in the navigation state (a confirmation
 * message) and removes it from the history entry, so a reload or Back does not show it again.
 * Other state members stay.
 */
export function useNavigationNotice(key: string): unknown {
  const location = useLocation();
  const navigate = useNavigate();
  const state = (location.state ?? null) as Record<string, unknown> | null;
  const [notice] = useState(() => state?.[key]);

  useEffect(() => {
    if (state === null || !(key in state)) {
      return;
    }
    const rest = Object.fromEntries(Object.entries(state).filter(([name]) => name !== key));
    void navigate(location.pathname + location.search, {
      replace: true,
      state: Object.keys(rest).length === 0 ? null : rest,
    });
  }, [key, location.pathname, location.search, navigate, state]);

  return notice;
}
