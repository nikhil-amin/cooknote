import { Link } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { PageShell } from '../../components/PageShell';

/** Neither the user's own recipe nor a public one (005 FR-020). */
export function RecipeUnavailable() {
  const signedIn = useAuth().status === 'signed-in';

  return (
    <PageShell title="Recipe not available" wide>
      <div className="stack">
        <p className="notice notice--warning">
          This recipe isn’t available. It may have been made private or deleted.
        </p>
        <p>
          <Link className="nav-link" to="/explore">
            Browse Explore
          </Link>
        </p>
        {signedIn && (
          <p>
            <Link className="nav-link" to="/">
              My Recipes
            </Link>
          </p>
        )}
      </div>
    </PageShell>
  );
}
