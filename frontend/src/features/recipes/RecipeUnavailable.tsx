import { Link, useLocation } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { PageShell } from '../../components/PageShell';
import { openedFromSaved } from '../saved/fromSaved';

/**
 * Neither the user's own recipe nor a public one (005 FR-020). The way back leads to Saved when
 * the recipe was opened from there (006 FR-010).
 */
export function RecipeUnavailable() {
  const signedIn = useAuth().status === 'signed-in';
  const fromSaved = openedFromSaved(useLocation().state);

  return (
    <PageShell title="Recipe not available" wide>
      <div className="stack">
        <p className="notice notice--warning">
          This recipe isn’t available. It may have been made private or deleted.
        </p>
        <p>
          <Link className="nav-link" to={fromSaved ? '/saved' : '/explore'}>
            {fromSaved ? 'Back to Saved' : 'Back to Explore'}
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
