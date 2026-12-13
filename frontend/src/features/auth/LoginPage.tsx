import { type SyntheticEvent, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { landingPath } from '../../auth/returnTo';
import { useAuth } from '../../auth/useAuth';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { PasswordField } from '../../components/forms/PasswordField';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { TextField } from '../../components/forms/TextField';
import { PageShell } from '../../components/PageShell';
import { type FormFailure, login, MESSAGES } from '../account/accountApi';
import { summaryItems } from './formHelpers';

const FIELD_ORDER = ['username', 'password'];

/** Login (FR-007, FR-014, FR-015, FR-030; contracts/ui-screens.md). */
export function LoginPage() {
  const auth = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    const outcome = await login(username, password);
    if (outcome.ok) {
      auth.signedIn(outcome.value.username, outcome.value.role);
      void navigate(landingPath(outcome.value.role, params.get('returnTo')), { replace: true });
      return;
    }
    setBusy(false);
    // Never leave a rejected or unsent password in the form.
    if (outcome.failure.code !== 'VALIDATION_FAILED') {
      setPassword('');
    }
    setFailure(outcome.failure);
    setAttempt((value) => value + 1);
  }

  const notice =
    auth.reason === 'deleted'
      ? 'Your account has been deleted.'
      : params.get('ended') === '1'
        ? MESSAGES.sessionEnded
        : null;
  const errors = failure?.fieldErrors ?? {};

  return (
    <PageShell title="Log in" className="page--auth">
      {notice !== null && <p className="notice">{notice}</p>}
      <form className="form" noValidate onSubmit={(event) => void submit(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, FIELD_ORDER)}
          message={failure?.message}
          attempt={attempt}
        />
        <TextField
          id="username"
          label="Username"
          value={username}
          onChange={setUsername}
          error={errors.username}
          autoComplete="username"
        />
        <PasswordField
          id="password"
          label="Password"
          value={password}
          onChange={setPassword}
          error={errors.password}
          autoComplete="current-password"
        />
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Logging in…">
            Log in
          </SubmitButton>
        </div>
      </form>
      <p className="auth-alt">
        New to CookNote?{' '}
        <Link className="nav-link" to="/register">
          Create an account
        </Link>
      </p>
      <p>
        <Link className="nav-link" to="/explore">
          Browse public recipes
        </Link>
      </p>
    </PageShell>
  );
}
