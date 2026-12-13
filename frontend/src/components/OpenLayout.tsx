import { useState } from 'react';
import { Navigate, useLocation } from 'react-router';
import { LoadingSession } from '../auth/RequireAuth';
import { useAuth } from '../auth/useAuth';
import { PublicLayout } from './PublicLayout';
import { SignedInLayout } from './SignedInLayout';

/**
 * The frame of the screens open to everyone: it depends on who is looking (005 research R11). A
 * user whose session ends here is sent to Login, as on every other screen.
 */
export function OpenLayout() {
  const auth = useAuth();
  const location = useLocation();
  const [wasSignedIn, setWasSignedIn] = useState(false);
  if (auth.status === 'signed-in' && !wasSignedIn) {
    setWasSignedIn(true);
  }

  if (auth.status === 'loading') {
    return <LoadingSession />;
  }
  // An administrator gets the public frame, with a way to their own area (009 research R4).
  if (auth.status === 'signed-in') {
    return auth.role === 'ADMIN' ? <PublicLayout /> : <SignedInLayout />;
  }
  if (wasSignedIn && auth.reason === 'ended') {
    const params = new URLSearchParams({
      ended: '1',
      returnTo: location.pathname + location.search,
    });
    return <Navigate to={`/login?${params.toString()}`} replace />;
  }
  return <PublicLayout />;
}
