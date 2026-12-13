import { type SyntheticEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { PasswordField } from '../../components/forms/PasswordField';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import { deleteAccount, type FormFailure } from './accountApi';

/** Delete account (FR-016, FR-023; contracts/ui-screens.md): warning first, then password. */
export function DeleteAccountPage() {
  const { signedOut } = useAuth();
  const navigate = useNavigate();
  const [password, setPassword] = useState('');
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    const outcome = await deleteAccount(password);
    setBusy(false);
    if (outcome.ok) {
      signedOut('deleted');
      void navigate('/login', { replace: true });
      return;
    }
    setPassword('');
    setFailure(outcome.failure);
    setAttempt((value) => value + 1);
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title="Delete account">
      <p className="notice notice--warning">
        Deleting your account is permanent and cannot be undone.
      </p>
      <form className="form" noValidate onSubmit={(event) => void submit(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, ['password'])}
          message={failure?.message}
          attempt={attempt}
        />
        <PasswordField
          id="password"
          label="Password"
          hint="Enter your password to confirm."
          value={password}
          onChange={setPassword}
          error={errors.password}
          autoComplete="current-password"
        />
        <div className="form__actions actions__apart-row">
          <SubmitButton busy={busy} busyLabel="Deleting account…" variant="danger">
            <Icon name="alert" />
            Delete my account
          </SubmitButton>
          <Link className="button button--quiet button-link" to="/account">
            Cancel
          </Link>
        </div>
      </form>
    </PageShell>
  );
}
