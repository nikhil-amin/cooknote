import type { ReactNode } from 'react';
import { usePageTitleAndFocus } from './usePageTitle';
import './forms/forms.css';

/** Common screen layout: brand line, one `<h1>` that receives focus, and the content. */
export function PageShell({
  title,
  children,
  wide = false,
  documentTitle,
}: {
  title: string;
  /** The browser title, when it says more than the heading. */
  documentTitle?: string;
  children: ReactNode;
  /** A wider column for screens with long content (review, original text). */
  wide?: boolean;
}) {
  const headingRef = usePageTitleAndFocus(title, documentTitle);
  return (
    <main className={wide ? 'page page--wide' : 'page'}>
      <p className="page__brand">CookNote</p>
      <h1 ref={headingRef} tabIndex={-1}>
        {title}
      </h1>
      {children}
    </main>
  );
}
