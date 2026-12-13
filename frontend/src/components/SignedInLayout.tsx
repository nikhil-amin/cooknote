import type { ReactNode } from 'react';
import { Outlet } from 'react-router';
import { AppNav } from './AppNav';
import { skipToContent } from './skipToContent';

/**
 * The frame of every signed-in screen: skip link, navigation, then the page — the matched route,
 * or `children` when a guard shows something else in its place.
 */
export function SignedInLayout({ children }: { children?: ReactNode }) {
  return (
    <div className="app-shell">
      <a className="skip-link" href="#main" onClick={skipToContent}>
        Skip to content
      </a>
      <AppNav />
      {children ?? <Outlet />}
    </div>
  );
}
