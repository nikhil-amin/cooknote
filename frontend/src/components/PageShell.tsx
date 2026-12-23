import type { ReactNode } from 'react';
import { BrandMark } from './BrandMark';
import { usePageTitleAndFocus } from './usePageTitle';
import './forms/forms.css';

/** Common screen layout: logo and wordmark, one `<h1>` that receives focus, and the content. */
export function PageShell({
  title,
  children,
  wide = false,
  documentTitle,
  className,
  lead,
}: {
  title: string;
  /** The browser title, when it says more than the heading. */
  documentTitle?: string;
  children: ReactNode;
  /** The full content frame, for lists and recipes; forms keep the narrower column. */
  wide?: boolean;
  /** A layout of the screen's own, such as the two-column recipe page. */
  className?: string;
  /** A line under the title (an explainer), part of the page header. */
  lead?: ReactNode;
}) {
  const headingRef = usePageTitleAndFocus(title, documentTitle);
  const classes = ['page', wide ? 'page--wide' : null, className ?? null].filter(Boolean);
  return (
    <main className={classes.join(' ')}>
      <p className="page__brand">
        <BrandMark />
        CookNote
      </p>
      <h1 ref={headingRef} tabIndex={-1}>
        {title}
      </h1>
      {lead}
      {children}
    </main>
  );
}
