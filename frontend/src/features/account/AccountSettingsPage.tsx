import { type SyntheticEvent, useState } from 'react';
import { Link } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { TextField } from '../../components/forms/TextField';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import {
  changeUsername,
  checkUsername,
  type FormFailure,
  type UsernameAvailability,
} from './accountApi';
import { useLogOut } from './useLogOut';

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
  const { username, signedIn } = useAuth();
  const { logOut, loggingOut, logoutMessage } = useLogOut();
  const [newUsername, setNewUsername] = useState('');
  const [availability, setAvailability] = useState('');
  const [checking, setChecking] = useState(false);
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [changedTo, setChangedTo] = useState<string | null>(null);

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
      signedIn(outcome.value.username, outcome.value.role);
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
        <ul className="row-group">
          <li>
            <Link className="row-group__item" to="/account/password">
              Change password
              <Icon name="chevron" />
            </Link>
          </li>
          <li>
            <Link className="row-group__item" to="/account/delete">
              Delete account
              <Icon name="chevron" />
            </Link>
          </li>
        </ul>
      </section>

      <p>
        <Link className="nav-link back-link" to="/">
          <Icon name="chevron" />
          Back to My Recipes
        </Link>
      </p>

      {logoutMessage !== null && (
        <p className="notice notice--warning" role="status">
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
