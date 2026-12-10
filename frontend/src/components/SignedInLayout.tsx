import type { MouseEvent } from 'react';
import { Outlet } from 'react-router';
import { AppNav } from './AppNav';

/** Moves focus to the page's `<main>`, past the navigation, without adding a history entry. */
function skipToContent(event: MouseEvent<HTMLAnchorElement>) {
  event.preventDefault();
  const main = document.querySelector('main');
  if (main !== null) {
    main.tabIndex = -1;
    main.focus();
  }
}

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
