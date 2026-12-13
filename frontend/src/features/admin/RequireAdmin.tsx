import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { LoadingSession } from '../../auth/RequireAuth';
import { useAuth } from '../../auth/useAuth';
import { SignedInLayout } from '../../components/SignedInLayout';
import { NoAccessPage } from './NoAccessPage';

/**
 * Shows the admin area to administrators only (009 FR-004, FR-007; contracts/ui-screens.md
 * "Guards and redirects"). This is convenience: the server refuses everyone else whatever the
 * browser shows. The area's own pages are not even rendered for others, so they request nothing.
 */
export function RequireAdmin({ children }: { children: ReactNode }) {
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
    params.set('returnTo', location.pathname + location.search);
    return <Navigate to={`/login?${params.toString()}`} replace />;
  }
  if (auth.role !== 'ADMIN') {
    return (
      <SignedInLayout>
        <NoAccessPage />
      </SignedInLayout>
    );
  }
  return children;
}
