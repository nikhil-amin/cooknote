import { Link } from 'react-router';
import { PageShell } from '../../components/PageShell';

export function NotFoundPage() {
  return (
    <PageShell title="Page not found">
      <p>There is no page at this address.</p>
      <p>
        <Link className="nav-link" to="/">
          Go to the start page
        </Link>
      </p>
    </PageShell>
  );
}
