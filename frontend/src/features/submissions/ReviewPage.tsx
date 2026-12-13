import { type SyntheticEvent, useEffect, useRef, useState } from 'react';
import { Link, Navigate, useNavigate, useParams } from 'react-router';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { PhotoPicker } from '../../components/photo/PhotoPicker';
import { isPhotoErrorCode, photoMessage } from '../../components/photo/photoMessages';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { PageShell } from '../../components/PageShell';
import { RecipeContentFields } from '../../components/recipe-editor/RecipeContentFields';
import {
  fieldOrder,
  toFormValues,
  toRecipeContent,
} from '../../components/recipe-editor/recipeForm';
import { type TextRow, textRow } from '../../components/recipe-editor/StepListEditor';
import { summaryItems } from '../auth/formHelpers';
import { NotesEditor } from './NotesEditor';
import { OriginalText, SubmissionNotFound } from './SubmissionNotFound';
import {
  type Draft,
  getSubmission,
  saveRecipe,
  type Submission,
  type SubmissionFailure,
} from './submissionsApi';
import './submissions.css';

type Load =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; submission: Submission };

/** AI-generated recipe review (FR-021–FR-023; contracts/ui-screens.md "Review"). */
export function ReviewPage() {
  const { id = '' } = useParams();
  const [load, setLoad] = useState<Load>({ state: 'loading' });

  useEffect(() => {
    let cancelled = false;
    void getSubmission(id).then((outcome) => {
      if (cancelled) {
        return;
      }
      if (outcome.ok) {
        setLoad({ state: 'loaded', submission: outcome.value });
      } else if (outcome.failure.code === 'SUBMISSION_NOT_FOUND') {
        setLoad({ state: 'not-found' });
      } else {
        setLoad({ state: 'error', message: outcome.failure.message ?? '' });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [id]);

  if (load.state === 'loaded') {
    const { submission } = load;
    // Only a ready draft can be reviewed; anything else shows its own state.
    if (submission.status !== 'ANALYSIS_READY' || submission.draft === null) {
      return <Navigate to={`/submissions/${submission.id}`} replace />;
    }
    return <ReviewForm submission={submission} draft={submission.draft} />;
  }
  return (
    <PageShell title="Review your recipe" wide>
      {load.state === 'loading' && <p role="status">Loading…</p>}
      {load.state === 'not-found' && <SubmissionNotFound />}
      {load.state === 'error' && <p className="notice notice--warning">{load.message}</p>}
    </PageShell>
  );
}

function ReviewForm({ submission, draft }: { submission: Submission; draft: Draft }) {
  const navigate = useNavigate();
  const [values, setValues] = useState(() => toFormValues(draft));
  const [notes, setNotes] = useState<TextRow[]>(() =>
    draft.notes.map((note) => textRow('note', note)),
  );
  const [announcement, setAnnouncement] = useState('');
  const [failure, setFailure] = useState<SubmissionFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const saving = useRef(false);
  // The chosen photo stays through failed saves and goes with the other edits on leaving.
  const [photo, setPhoto] = useState<File | null>(null);

  function fail(next: SubmissionFailure) {
    setFailure(next);
    setAttempt((value) => value + 1);
  }

  async function save(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving.current) {
      return;
    }
    const form = toRecipeContent(values);
    if (!form.ok) {
      fail({ fieldErrors: form.fieldErrors, transient: false });
      return;
    }
    saving.current = true;
    setBusy(true);
    const outcome = await saveRecipe(submission.id, form.content, photo);
    saving.current = false;
    setBusy(false);
    if (
      outcome.ok ||
      outcome.failure.code === 'SUBMISSION_ALREADY_SAVED' ||
      outcome.failure.code === 'SUBMISSION_STATUS_CONFLICT'
    ) {
      void navigate(`/submissions/${submission.id}`);
      return;
    }
    // Every edit, and the chosen photo, stays on screen.
    const { code } = outcome.failure;
    if (isPhotoErrorCode(code)) {
      // Shown at the picker and listed in the summary like a field problem.
      fail({
        fieldErrors: { photo: outcome.failure.message ?? photoMessage(code) },
        code,
        transient: false,
      });
      return;
    }
    fail(outcome.failure);
  }

  const errors = failure?.fieldErrors ?? {};

  return (
    <PageShell title="Review your recipe" wide>
      <form className="form" noValidate onSubmit={(event) => void save(event)}>
        <p>Check the draft against your text, change anything you like, then save it.</p>
        <OriginalText text={submission.originalText} collapsible />
        <FormErrorSummary
          errors={summaryItems(errors, [...fieldOrder(values), 'photo'])}
          message={failure?.message}
          attempt={attempt}
        />
        <RecipeContentFields
          values={values}
          onChange={(change) => {
            setValues((current) => ({ ...current, ...change }));
          }}
          errors={errors}
          announcement={announcement}
          onAnnounce={setAnnouncement}
        />
        <NotesEditor rows={notes} onChange={setNotes} onAnnounce={setAnnouncement} />
        <PhotoPicker
          id="photo"
          file={photo}
          onChange={(file) => {
            setPhoto(file);
            if (errors.photo !== undefined) {
              setFailure(null);
            }
          }}
          error={errors.photo}
          disabled={busy}
        />
        <p className="visually-hidden" role="status">
          {busy && photo !== null ? 'Saving recipe and photo…' : ''}
        </p>
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Saving…">
            Save Recipe
          </SubmitButton>
          <Link to={`/submissions/${submission.id}`}>Cancel</Link>
        </div>
      </form>
    </PageShell>
  );
}
