import { type SyntheticEvent, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { PasswordField } from '../../components/forms/PasswordField';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import { changePassword, type FormFailure } from './accountApi';

const FIELD_ORDER = ['currentPassword', 'newPassword', 'newPasswordConfirmation'];
const CHANGED = 'Password changed. Other devices have been signed out.';

interface Props {
  /**
   * Where the administration area sends the administrator back to (009 research R14). Without it
   * the page stays put after the change, and Cancel leads to Account settings.
   */
  returnTo?: string;
}

/** Change password (FR-013, FR-020; contracts/ui-screens.md). */
export function ChangePasswordPage({ returnTo }: Props) {
  const navigate = useNavigate();
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [newPasswordConfirmation, setNewPasswordConfirmation] = useState('');
  const [failure, setFailure] = useState<FormFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [changed, setChanged] = useState(false);

  function clearPasswords() {
    setCurrentPassword('');
    setNewPassword('');
    setNewPasswordConfirmation('');
  }

  async function submit(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setChanged(false);
    const outcome = await changePassword({ currentPassword, newPassword, newPasswordConfirmation });
    setBusy(false);
    if (outcome.ok) {
      clearPasswords();
      setFailure(null);
      if (returnTo !== undefined) {
        void navigate(returnTo, { state: { flash: CHANGED } });
        return;
      }
      setChanged(true);
      return;
    }
    if (outcome.failure.transient) {
      clearPasswords();
    }
    setFailure(outcome.failure);
    setAttempt((value) => value + 1);
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title="Change password">
      {changed && (
        <p className="confirmation" role="status">
          {CHANGED}
        </p>
      )}
      <form className="form" noValidate onSubmit={(event) => void submit(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, FIELD_ORDER)}
          message={failure?.message}
          attempt={attempt}
        />
        <PasswordField
          id="currentPassword"
          label="Current password"
          value={currentPassword}
          onChange={setCurrentPassword}
          error={errors.currentPassword}
          autoComplete="current-password"
        />
        <PasswordField
          id="newPassword"
          label="New password"
          hint="At least 8 characters."
          value={newPassword}
          onChange={setNewPassword}
          error={errors.newPassword}
          autoComplete="new-password"
        />
        <PasswordField
          id="newPasswordConfirmation"
          label="Confirm new password"
          value={newPasswordConfirmation}
          onChange={setNewPasswordConfirmation}
          error={errors.newPasswordConfirmation}
          autoComplete="new-password"
        />
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Changing password…">
            Change password
          </SubmitButton>
          <Link className="button button--quiet button-link" to={returnTo ?? '/account'}>
            Cancel
          </Link>
        </div>
      </form>
    </PageShell>
  );
}
