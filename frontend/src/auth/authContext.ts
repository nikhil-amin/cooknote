import { createContext } from 'react';

export type AuthStatus = 'loading' | 'signed-in' | 'signed-out';

/** Why the user is signed out: shown as a notice on the Login screen. */
export type SignOutReason = 'logout' | 'ended' | 'deleted';

export interface AuthContextValue {
  status: AuthStatus;
  username: string | null;
  reason: SignOutReason | null;
  signedIn: (username: string) => void;
  signedOut: (reason?: SignOutReason) => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);
