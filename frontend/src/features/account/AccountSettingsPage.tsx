import { type SyntheticEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { TextField } from '../../components/forms/TextField';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import {
  changeUsername,
  checkUsername,
  type FormFailure,
  logout,
  type UsernameAvailability,
} from './accountApi';

const USERNAME_RULE = '3 to 30 letters, digits or underscores.';

function availabilityText({ username, available, reason }: UsernameAvailability): string {
  if (available) {
    return `${username} is available.`;
  }
  if (reason === 'USERNAME_INVALID') {
    return `${username} is not valid. Use ${USERNAME_RULE}`;
  }
  return `${username} is not available.`;
}

/** Account settings (FR-008, FR-024; contracts/ui-screens.md): username change, links, log out. */
export function AccountSettingsPage() {
  const { username, signedIn, signedOut } = useAuth();
  const navigate = useNavigate();
  const [loggingOut, setLoggingOut] = useState(false);
  const [logoutMessage, setLogoutMessage] = useState<string | null>(null);
  const [newUsername, setNewUsername] = useState('');
  const [availability, setAvailability] = useState('');
  const [checking, setChecking] = useState(false);
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [changedTo, setChangedTo] = useState<string | null>(null);

  async function logOut() {
    setLoggingOut(true);
    setLogoutMessage(null);
    const outcome = await logout();
    if (outcome.ok) {
      signedOut('logout');
      void navigate('/login', { replace: true });
      return;
    }
    setLoggingOut(false);
    setLogoutMessage(outcome.failure.message ?? null);
  }

  async function check() {
    setChecking(true);
    setAvailability('');
    const outcome = await checkUsername(newUsername);
    setChecking(false);
    setAvailability(outcome.ok ? availabilityText(outcome.value) : (outcome.failure.message ?? ''));
  }

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setChangedTo(null);
    const outcome = await changeUsername(newUsername);
    setBusy(false);
    if (outcome.ok) {
      setFailure(null);
      setAvailability('');
      setNewUsername('');
      setChangedTo(outcome.value.username);
      signedIn(outcome.value.username);
      return;
    }
    setFailure(outcome.failure);
    setAttempt((value) => value + 1);
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title="Account settings">
      <section className="card" aria-labelledby="current-username-heading">
        <h2 id="current-username-heading">Username</h2>
        <p>
          Your username is <strong>{username}</strong>.
        </p>
        {changedTo !== null && (
          <p className="confirmation" role="status">
            Username changed to {changedTo}
          </p>
        )}
        <form className="form" noValidate onSubmit={(event) => void submit(event)}>
          <FormErrorSummary
            errors={summaryItems(errors, ['username'])}
            message={failure?.message}
            attempt={attempt}
          />
          <TextField
            id="username"
            label="New username"
            hint={USERNAME_RULE}
            value={newUsername}
            onChange={setNewUsername}
            error={errors.username}
            autoComplete="username"
          />
          <p className="field__hint" aria-live="polite">
            {availability}
          </p>
          <div className="form__actions">
            <button
              type="button"
              className="button button--secondary"
              disabled={checking}
              onClick={() => void check()}
            >
              {checking ? 'Checking…' : 'Check availability'}
            </button>
            <SubmitButton busy={busy} busyLabel="Saving username…">
              Save username
            </SubmitButton>
          </div>
        </form>
      </section>

      <section className="card" aria-labelledby="security-heading">
        <h2 id="security-heading">Security</h2>
        <ul className="link-list">
          <li>
            <Link className="nav-link" to="/account/password">
              Change password
            </Link>
          </li>
          <li>
            <Link className="nav-link" to="/account/delete">
              Delete account
            </Link>
          </li>
        </ul>
      </section>

      <p>
        <Link className="nav-link" to="/">
          Back to My Recipes
        </Link>
      </p>

      {logoutMessage !== null && (
        <p className="form-summary" role="status">
          {logoutMessage}
        </p>
      )}
      <div className="form__actions">
        <button
          type="button"
          className="button button--secondary"
          disabled={loggingOut}
          onClick={() => void logOut()}
        >
          {loggingOut ? 'Logging out…' : 'Log out'}
        </button>
      </div>
    </PageShell>
  );
}
