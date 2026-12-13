import { Link } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';

export function NotFoundPage() {
  return (
    <PageShell title="Page not found">
      <EmptyState
        icon="compass"
        action={
          <Link className="button button--secondary button-link" to="/">
            Go to the start page
          </Link>
        }
      >
        <p>There is no page at this address.</p>
      </EmptyState>
    </PageShell>
  );
}
