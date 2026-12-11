import type { MouseEvent } from 'react';

/** Moves focus to the page's `<main>`, past the navigation, without adding a history entry. */
export function skipToContent(event: MouseEvent<HTMLAnchorElement>) {
  event.preventDefault();
  const main = document.querySelector('main');
  if (main !== null) {
    main.tabIndex = -1;
    main.focus();
  }
}
