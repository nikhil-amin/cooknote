import { type SyntheticEvent, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { codePointLength, TextAreaField } from '../../components/forms/TextAreaField';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import { submit, type SubmissionFailure } from './submissionsApi';
import './submissions.css';

export const TEXT_MAX = 10_000;

export const ADD_MESSAGES = {
  required: 'Enter a recipe description.',
  tooLong: 'Use 10,000 characters or fewer.',
} as const;

/** Add Recipe (FR-001, FR-002, FR-032; contracts/ui-screens.md). */
export function AddRecipePage() {
  const navigate = useNavigate();
  const [text, setText] = useState('');
  const [failure, setFailure] = useState<SubmissionFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  // A second click before React re-renders the disabled button must not send again (FR-032).
  const sending = useRef(false);

  function fail(next: SubmissionFailure) {
    setFailure(next);
    setAttempt((value) => value + 1);
  }

  async function send(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending.current) {
      return;
    }
    if (text.trim() === '') {
      fail({ fieldErrors: { text: ADD_MESSAGES.required }, transient: false });
      return;
    }
    if (codePointLength(text) > TEXT_MAX) {
      fail({ fieldErrors: { text: ADD_MESSAGES.tooLong }, transient: false });
      return;
    }
    sending.current = true;
    setBusy(true);
    const outcome = await submit(text);
    sending.current = false;
    setBusy(false);
    if (outcome.ok) {
      void navigate(`/submissions/${outcome.value.id}`);
      return;
    }
    // The typed text always stays on screen.
    fail(outcome.failure);
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title="Add a recipe">
      <form className="form" noValidate onSubmit={(event) => void send(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, ['text'])}
          message={failure?.message}
          attempt={attempt}
        />
        <TextAreaField
          id="text"
          label="Recipe description"
          hint="Describe how you cook it, in your own words."
          value={text}
          onChange={setText}
          error={errors.text}
          rows={12}
          maxLength={TEXT_MAX}
        />
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Sending…">
            Analyse Recipe
          </SubmitButton>
          <Link to="/">Cancel</Link>
        </div>
      </form>
    </PageShell>
  );
}
