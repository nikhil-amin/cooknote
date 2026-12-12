import { useState } from 'react';
import { useNavigate } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { logout } from './accountApi';

/** Logging out, shared by Account settings and the personal profile (007 research R11). */
export function useLogOut() {
  const { signedOut } = useAuth();
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);
  const [logoutMessage, setLogoutMessage] = useState<string | null>(null);

  async function logOut() {
    setLoggingOut(true);
    setLogoutMessage(null);
    const outcome = await logout();
    if (outcome.ok) {
      signedOut('logout');
      void navigate('/login', { replace: true });
      return;
    }
    setLoggingOut(false);
    setLogoutMessage(outcome.failure.message ?? null);
  }

  return { logOut, loggingOut, logoutMessage };
}
