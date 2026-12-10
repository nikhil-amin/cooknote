import type { ReactNode } from 'react';
import { Navigate } from 'react-router';
import { LoadingSession } from './RequireAuth';
import { useAuth } from './useAuth';

/** Login and Registration: a signed-in user is sent to the landing page instead. */
export function RequireAnonymous({ children }: { children: ReactNode }) {
  const auth = useAuth();

  if (auth.status === 'loading') {
    return <LoadingSession />;
  }
  if (auth.status === 'signed-in') {
    return <Navigate to="/" replace />;
  }
  return children;
}
