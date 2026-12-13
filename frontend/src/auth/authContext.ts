import { createContext } from 'react';

export type AuthStatus = 'loading' | 'signed-in' | 'signed-out';

/** Why the user is signed out: shown as a notice on the Login screen. */
export type SignOutReason = 'logout' | 'ended' | 'deleted';

/** What an account may do; an administrator works only in the admin area (009 FR-007). */
export type Role = 'USER' | 'ADMIN';

/** The role in a response body; anything but `ADMIN` is a user, and the server enforces it. */
export function toRole(value: unknown): Role {
  return value === 'ADMIN' ? 'ADMIN' : 'USER';
}

export interface AuthContextValue {
  status: AuthStatus;
  username: string | null;
  /** The signed-in account's role, or null when not signed in. */
  role: Role | null;
  reason: SignOutReason | null;
  signedIn: (username: string, role: Role) => void;
  signedOut: (reason?: SignOutReason) => void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);
