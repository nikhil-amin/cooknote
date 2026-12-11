import { Outlet } from 'react-router';
import { AppNav } from './AppNav';
import { skipToContent } from './skipToContent';

/** The frame of every signed-in screen: skip link, navigation, then the page. */
export function SignedInLayout() {
  return (
    <div className="app-shell">
      <a className="skip-link" href="#main" onClick={skipToContent}>
        Skip to content
      </a>
      <AppNav />
      <Outlet />
    </div>
  );
}
