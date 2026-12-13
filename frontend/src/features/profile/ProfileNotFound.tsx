import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';

/** The one answer for every address without a profile (007 FR-007). */
export function ProfileNotFound({ children }: { children?: ReactNode }) {
  return (
    <PageShell title="Profile not found" wide>
      <div className="stack">
        <EmptyState
          icon="person"
          tone="error"
          action={
            <Link className="button button--secondary button-link" to="/explore">
              Go to Explore
            </Link>
          }
        >
          <p>This profile doesn’t exist or is no longer available.</p>
        </EmptyState>
        {children}
      </div>
    </PageShell>
  );
}
