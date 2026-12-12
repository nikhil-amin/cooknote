import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { PageShell } from '../../components/PageShell';

/** The one answer for every address without a profile (007 FR-007). */
export function ProfileNotFound({ children }: { children?: ReactNode }) {
  return (
    <PageShell title="Profile not found" wide>
      <div className="stack">
        <p className="notice notice--warning">
          This profile doesn’t exist or is no longer available.
        </p>
        <p>
          <Link className="nav-link" to="/explore">
            Go to Explore
          </Link>
        </p>
        {children}
      </div>
    </PageShell>
  );
}
