import { useEffect, useRef } from 'react';

/**
 * Sets the document title ("Log in · CookNote") and moves focus to the page's `<h1>` after
 * navigation, so screen-reader users hear where they are (contracts/ui-screens.md). Attach the
 * returned ref to the `<h1>`, which needs `tabIndex={-1}`.
 */
export function usePageTitleAndFocus(title: string) {
  const headingRef = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    document.title = `${title} · CookNote`;
    headingRef.current?.focus();
  }, [title]);

  return headingRef;
}
