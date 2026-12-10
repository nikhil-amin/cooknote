import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { PageShell } from '../../components/PageShell';
import { logout } from './accountApi';

/** Landing page for a signed-in user; temporary until My Recipes exists (contracts/ui-screens.md). */
export function LandingPage() {
  const auth = useAuth();
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  async function logOut() {
    setBusy(true);
    setMessage(null);
    const outcome = await logout();
    if (outcome.ok) {
      auth.signedOut('logout');
      void navigate('/login', { replace: true });
      return;
    }
    setBusy(false);
    setMessage(outcome.failure.message ?? null);
  }

  return (
    <PageShell title="Welcome">
      <p className="card">
        Signed in as <strong>{auth.username}</strong>
      </p>
      <p className="form__actions">
        <Link className="button button--primary button-link" to="/recipes/new">
          Add Recipe
        </Link>
      </p>
      <ul className="link-list">
        <li>
          <Link className="nav-link" to="/submissions">
            Pending AI submissions
          </Link>
        </li>
        <li>
          <Link className="nav-link" to="/account">
            Account settings
          </Link>
        </li>
      </ul>
      {message !== null && (
        <p className="form-summary" role="status">
          {message}
        </p>
      )}
      <div className="form__actions">
        <button
          type="button"
          className="button button--secondary"
          disabled={busy}
          onClick={() => void logOut()}
        >
          {busy ? 'Logging out…' : 'Log out'}
        </button>
      </div>
    </PageShell>
  );
}
