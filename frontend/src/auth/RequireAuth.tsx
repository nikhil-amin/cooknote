import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useAuth } from './useAuth';

/**
 * Shows its children only when signed in; otherwise goes to Login with a return path (FR-030). A
 * visitor at the home address goes to Explore instead, unless their session just ended (005
 * FR-025).
 */
export function RequireAuth({ children }: { children: ReactNode }) {
  const auth = useAuth();
  const location = useLocation();

  if (auth.status === 'loading') {
    return <LoadingSession />;
  }
  if (auth.status === 'signed-out') {
    if (location.pathname === '/' && auth.reason !== 'ended') {
      return <Navigate to="/explore" replace />;
    }
    const params = new URLSearchParams();
    if (auth.reason === 'ended') {
      params.set('ended', '1');
    }
    params.set('returnTo', location.pathname);
    return <Navigate to={`/login?${params.toString()}`} replace />;
  }
  // An administrator has no user screens (009 research R4).
  if (auth.role === 'ADMIN') {
    return <Navigate to="/admin" replace />;
  }
  return children;
}

export function LoadingSession() {
  return (
    <p className="page loading-line" role="status">
      Loading…
    </p>
  );
}
