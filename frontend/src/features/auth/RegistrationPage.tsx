import { type SyntheticEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { PasswordField } from '../../components/forms/PasswordField';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { TextField } from '../../components/forms/TextField';
import { PageShell } from '../../components/PageShell';
import { type FormFailure, getAccount, register } from '../account/accountApi';
import { summaryItems } from './formHelpers';

const NO_RECOVERY_NOTICE =
  'CookNote has no password recovery. If you forget your password, your account cannot be recovered.';

const FIELD_ORDER = ['username', 'password', 'passwordConfirmation'];

/** Registration (FR-001, FR-002; contracts/ui-screens.md). */
export function RegistrationPage() {
  const auth = useAuth();
  const navigate = useNavigate();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [passwordConfirmation, setPasswordConfirmation] = useState('');
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    const outcome = await register({ username, password, passwordConfirmation });
    if (outcome.ok) {
      auth.signedIn(outcome.value.username, outcome.value.role);
      void navigate('/', { replace: true });
      return;
    }
    if (outcome.failure.code === 'ALREADY_AUTHENTICATED') {
      const current = await getAccount();
      if (current.ok) {
        auth.signedIn(current.value.username, current.value.role);
        void navigate('/', { replace: true });
        return;
      }
    }
    setBusy(false);
    if (outcome.failure.transient) {
      setPassword('');
      setPasswordConfirmation('');
    }
    setFailure(outcome.failure);
    setAttempt((value) => value + 1);
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title="Create account" className="page--auth">
      <p className="notice">{NO_RECOVERY_NOTICE}</p>
      <form className="form" noValidate onSubmit={(event) => void submit(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, FIELD_ORDER)}
          message={failure?.message}
          attempt={attempt}
        />
        <TextField
          id="username"
          label="Username"
          hint="3 to 30 letters, digits or underscores."
          value={username}
          onChange={setUsername}
          error={errors.username}
          autoComplete="username"
        />
        <PasswordField
          id="password"
          label="Password"
          hint="At least 8 characters."
          value={password}
          onChange={setPassword}
          error={errors.password}
          autoComplete="new-password"
        />
        <PasswordField
          id="passwordConfirmation"
          label="Confirm password"
          value={passwordConfirmation}
          onChange={setPasswordConfirmation}
          error={errors.passwordConfirmation}
          autoComplete="new-password"
        />
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Creating account…">
            Create account
          </SubmitButton>
        </div>
      </form>
      <p className="auth-alt">
        Already have an account?{' '}
        <Link className="nav-link" to="/login">
          Log in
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
