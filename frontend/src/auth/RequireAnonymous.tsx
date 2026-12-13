import type { ReactNode } from 'react';
import { Navigate, useSearchParams } from 'react-router';
import { landingPath } from './returnTo';
import { LoadingSession } from './RequireAuth';
import { useAuth } from './useAuth';

/**
 * Login and Registration: a signed-in user is sent to the return address, or else the landing
 * page. This also runs the moment Login succeeds, ahead of the screen's own navigation, so both
 * must go to the same place (FR-030).
 */
export function RequireAnonymous({ children }: { children: ReactNode }) {
  const auth = useAuth();
  const [params] = useSearchParams();

  if (auth.status === 'loading') {
    return <LoadingSession />;
  }
  if (auth.status === 'signed-in') {
    return <Navigate to={landingPath(auth.role, params.get('returnTo'))} replace />;
  }
  return children;
}
