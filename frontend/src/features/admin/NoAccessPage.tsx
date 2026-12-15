import { Link } from 'react-router';
import { PageShell } from '../../components/PageShell';

/** What a signed-in user sees at an admin address. */
export function NoAccessPage() {
  return (
    <PageShell title="You don’t have access to this page">
      <p>This part of CookNote is for administrators.</p>
      <p>
        <Link className="nav-link" to="/">
          Go to My Recipes
        </Link>
      </p>
    </PageShell>
  );
}
