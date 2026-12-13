import { type ReactNode, useCallback, useEffect, useMemo, useState } from 'react';
import { getJson, onNotAuthenticated, SESSION_PATH } from '../api/client';
import {
  AuthContext,
  type AuthContextValue,
  type AuthStatus,
  type Role,
  type SignOutReason,
  toRole,
} from './authContext';

interface SessionBody {
  authenticated: boolean;
  account?: { username: string; role?: string };
}

interface AuthState {
  status: AuthStatus;
  username: string | null;
  role: Role | null;
  reason: SignOutReason | null;
}

/**
 * Holds the sign-in state (research R18). It asks `GET /api/v1/session` once on load, which also
 * gives the browser its CSRF cookie, and switches to signed-out when any request reports that
 * the session has ended.
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({
    status: 'loading',
    username: null,
    role: null,
    reason: null,
  });

  useEffect(() => {
    let active = true;
    void getJson<SessionBody>(SESSION_PATH).then((result) => {
      if (!active) {
        return;
      }
      const body =
        result.kind === 'response' && result.ok ? (result.body as SessionBody | null) : null;
      if (body?.authenticated === true && typeof body.account?.username === 'string') {
        setState({
          status: 'signed-in',
          username: body.account.username,
          role: toRole(body.account.role),
          reason: null,
        });
      } else {
        setState((current) =>
          current.status === 'loading'
            ? { status: 'signed-out', username: null, role: null, reason: null }
            : current,
        );
      }
    });
    return () => {
      active = false;
    };
  }, []);

  useEffect(
    () =>
      onNotAuthenticated(() => {
        setState((current) =>
          current.status === 'signed-in'
            ? { status: 'signed-out', username: null, role: null, reason: 'ended' }
            : current,
        );
      }),
    [],
  );

  const signedIn = useCallback((username: string, role: Role) => {
    setState({ status: 'signed-in', username, role, reason: null });
  }, []);

  const signedOut = useCallback((reason: SignOutReason = 'logout') => {
    setState({ status: 'signed-out', username: null, role: null, reason });
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({ ...state, signedIn, signedOut }),
    [state, signedIn, signedOut],
  );

  return <AuthContext value={value}>{children}</AuthContext>;
}
