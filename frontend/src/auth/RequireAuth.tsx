import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useAuth } from './useAuth';

/** Shows its children only when signed in; otherwise goes to Login with a return path (FR-030). */
export function RequireAuth({ children }: { children: ReactNode }) {
  const auth = useAuth();
  const location = useLocation();

  if (auth.status === 'loading') {
    return <LoadingSession />;
  }
  if (auth.status === 'signed-out') {
    const params = new URLSearchParams();
    if (auth.reason === 'ended') {
      params.set('ended', '1');
    }
    params.set('returnTo', location.pathname);
    return <Navigate to={`/login?${params.toString()}`} replace />;
  }
  return children;
}

export function LoadingSession() {
  return (
    <p className="page" role="status">
      Loading…
    </p>
  );
}
