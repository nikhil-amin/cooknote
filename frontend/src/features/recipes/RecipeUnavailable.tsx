import { Link, useLocation } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { PageShell } from '../../components/PageShell';
import { openedFromProfile } from '../profile/fromProfile';
import { openedFromSaved } from '../saved/fromSaved';

/**
 * Neither the user's own recipe nor a public one (005 FR-020). The way back leads to the profile
 * (007 FR-008) or to Saved (006 FR-010) when the recipe was opened from there.
 */
export function RecipeUnavailable() {
  const signedIn = useAuth().status === 'signed-in';
  const state: unknown = useLocation().state;
  const profile = openedFromProfile(state);
  const back =
    profile !== null
      ? { to: `/cooks/${profile}`, label: `Back to ${profile}’s profile` }
      : openedFromSaved(state)
        ? { to: '/saved', label: 'Back to Saved' }
        : { to: '/explore', label: 'Back to Explore' };

  return (
    <PageShell title="Recipe not available" wide>
      <div className="stack">
        <p className="notice notice--warning">
          This recipe isn’t available. It may have been made private or deleted.
        </p>
        <p>
          <Link className="nav-link" to={back.to}>
            {back.label}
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
