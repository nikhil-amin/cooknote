import { type SyntheticEvent, useEffect, useRef, useState } from 'react';
import { Link, Navigate, useNavigate, useParams } from 'react-router';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { FieldErrorText, TextField } from '../../components/forms/TextField';
import { PageShell } from '../../components/PageShell';
import { summaryItems } from '../auth/formHelpers';
import { IngredientListEditor, type IngredientRow, ingredientRow } from './IngredientListEditor';
import { NotesEditor } from './NotesEditor';
import { StepListEditor, type TextRow, textRow } from './StepListEditor';
import { OriginalText, SubmissionNotFound } from './SubmissionNotFound';
import {
  type Classification,
  type Draft,
  getSubmission,
  type RecipeContent,
  saveRecipe,
  type Submission,
  type SubmissionFailure,
} from './submissionsApi';
import './submissions.css';

export const MINUTES_INVALID = 'Enter a whole number of minutes, or leave it empty.';
export const MINUTES_HINT = 'Empty means Not specified.';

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

/** Empty → null; a whole number → that number; anything else → invalid. */
export function parseMinutes(value: string): number | null | 'invalid' {
  const trimmed = value.trim();
  if (trimmed === '') {
    return null;
  }
  return /^\d+$/.test(trimmed) ? Number(trimmed) : 'invalid';
}

function emptyToNull(value: string): string | null {
  return value.trim() === '' ? null : value;
}

function ReviewForm({ submission, draft }: { submission: Submission; draft: Draft }) {
  const navigate = useNavigate();
  const [name, setName] = useState(draft.name);
  const [classification, setClassification] = useState<Classification>(draft.classification);
  const [ingredients, setIngredients] = useState<IngredientRow[]>(() =>
    draft.ingredients.map((item) => ingredientRow(item.name, item.quantity ?? '', item.unit ?? '')),
  );
  const [steps, setSteps] = useState<TextRow[]>(() =>
    draft.steps.map((step) => textRow('step', step)),
  );
  const [prepMinutes, setPrepMinutes] = useState(draft.prepMinutes?.toString() ?? '');
  const [cookMinutes, setCookMinutes] = useState(draft.cookMinutes?.toString() ?? '');
  const [servings, setServings] = useState(draft.servings ?? '');
  const [notes, setNotes] = useState<TextRow[]>(() =>
    draft.notes.map((note) => textRow('note', note)),
  );
  const [announcement, setAnnouncement] = useState('');
  const [failure, setFailure] = useState<SubmissionFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const saving = useRef(false);

  function fail(next: SubmissionFailure) {
    setFailure(next);
    setAttempt((value) => value + 1);
  }

  async function save(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving.current) {
      return;
    }
    const prep = parseMinutes(prepMinutes);
    const cook = parseMinutes(cookMinutes);
    if (prep === 'invalid' || cook === 'invalid') {
      const fieldErrors: Partial<Record<string, string>> = {};
      if (prep === 'invalid') {
        fieldErrors.prepMinutes = MINUTES_INVALID;
      }
      if (cook === 'invalid') {
        fieldErrors.cookMinutes = MINUTES_INVALID;
      }
      fail({ fieldErrors, transient: false });
      return;
    }
    const content: RecipeContent = {
      name,
      classification,
      ingredients: ingredients.map((row) => ({
        name: row.name,
        quantity: emptyToNull(row.quantity),
        unit: emptyToNull(row.unit),
      })),
      steps: steps.map((row) => row.text),
      prepMinutes: prep,
      cookMinutes: cook,
      servings: emptyToNull(servings),
    };
    saving.current = true;
    setBusy(true);
    const outcome = await saveRecipe(submission.id, content);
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
    // Every edit stays on screen.
    fail(outcome.failure);
  }

  const errors = failure?.fieldErrors ?? {};
  const fieldOrder = [
    'name',
    'classification',
    'ingredients',
    ...ingredients.flatMap((_, index) =>
      ['name', 'quantity', 'unit'].map((field) => `ingredients-${String(index)}-${field}`),
    ),
    'steps',
    ...steps.map((_, index) => `steps-${String(index)}`),
    'prepMinutes',
    'cookMinutes',
    'servings',
  ];

  return (
    <PageShell title="Review your recipe" wide>
      <form className="form" noValidate onSubmit={(event) => void save(event)}>
        <p>Check the draft against your text, change anything you like, then save it.</p>
        <OriginalText text={submission.originalText} collapsible />
        <FormErrorSummary
          errors={summaryItems(errors, fieldOrder)}
          message={failure?.message}
          attempt={attempt}
        />
        <TextField
          id="name"
          label="Recipe name"
          value={name}
          onChange={setName}
          error={errors.name}
        />
        <fieldset
          className="field-group"
          aria-describedby={
            errors.classification !== undefined ? 'classification-error' : undefined
          }
        >
          <legend>Classification</legend>
          {errors.classification !== undefined && (
            <FieldErrorText id="classification-error" message={errors.classification} />
          )}
          <label className="radio-option">
            <input
              id="classification"
              type="radio"
              name="classification"
              value="VEG"
              checked={classification === 'VEG'}
              onChange={() => {
                setClassification('VEG');
              }}
            />
            Veg
          </label>
          <label className="radio-option">
            <input
              type="radio"
              name="classification"
              value="NON_VEG"
              checked={classification === 'NON_VEG'}
              onChange={() => {
                setClassification('NON_VEG');
              }}
            />
            Non-veg
          </label>
        </fieldset>
        <IngredientListEditor
          rows={ingredients}
          onChange={setIngredients}
          errors={errors}
          onAnnounce={setAnnouncement}
        />
        <StepListEditor
          rows={steps}
          onChange={setSteps}
          errors={errors}
          onAnnounce={setAnnouncement}
        />
        <div className="minutes-fields">
          <TextField
            id="prepMinutes"
            label="Preparation minutes"
            hint={MINUTES_HINT}
            value={prepMinutes}
            onChange={setPrepMinutes}
            error={errors.prepMinutes}
          />
          <TextField
            id="cookMinutes"
            label="Cooking minutes"
            hint={MINUTES_HINT}
            value={cookMinutes}
            onChange={setCookMinutes}
            error={errors.cookMinutes}
          />
        </div>
        <TextField
          id="servings"
          label="Servings"
          value={servings}
          onChange={setServings}
          error={errors.servings}
        />
        <NotesEditor rows={notes} onChange={setNotes} onAnnounce={setAnnouncement} />
        <p className="visually-hidden" role="status">
          {announcement}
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
