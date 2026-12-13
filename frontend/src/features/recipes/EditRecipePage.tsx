import { type SyntheticEvent, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { SubmitButton } from '../../components/forms/SubmitButton';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';
import { RecipeContentFields } from '../../components/recipe-editor/RecipeContentFields';
import {
  fieldOrder,
  toFormValues,
  toRecipeContent,
} from '../../components/recipe-editor/recipeForm';
import { summaryItems } from '../auth/formHelpers';
import type { SubmissionFailure } from '../submissions/submissionsApi';
import { listSearchOf } from './RecipeDetailsPage';
import { getRecipe, type Recipe, updateRecipe } from './recipesApi';
import { RecipeNotFound } from './RecipeNotFound';
import { useRecipe } from './useRecipe';
import './recipes.css';

const TITLE = 'Edit recipe';

/** Edit recipe (004 FR-009–FR-012; contracts/ui-screens.md). */
export function EditRecipePage() {
  const { id = '' } = useParams();
  const load = useRecipe(id);
  /** The latest version, once the user has reloaded it after a conflict. */
  const [reloaded, setReloaded] = useState<Recipe | null>(null);
  const [gone, setGone] = useState(false);

  const recipe = reloaded ?? (load.state === 'loaded' ? load.recipe : null);

  if (recipe !== null && !gone) {
    return (
      // A new version starts a fresh form with its values.
      <EditForm
        key={`${recipe.id}-${String(recipe.version)}`}
        recipe={recipe}
        onReloaded={setReloaded}
        onGone={() => {
          setGone(true);
        }}
      />
    );
  }
  return (
    <PageShell title={TITLE} wide>
      {gone && <RecipeNotFound message="This recipe no longer exists." />}
      {!gone && load.state === 'loading' && (
        <p className="loading-line" role="status">
          Loading…
        </p>
      )}
      {!gone && load.state === 'not-found' && <RecipeNotFound />}
      {!gone && load.state === 'error' && (
        <EmptyState icon="alert" tone="error">
          <p>{load.message}</p>
        </EmptyState>
      )}
    </PageShell>
  );
}

function EditForm({
  recipe,
  onReloaded,
  onGone,
}: {
  recipe: Recipe;
  onReloaded: (latest: Recipe) => void;
  onGone: () => void;
}) {
  const navigate = useNavigate();
  const listSearch = listSearchOf(useLocation().state);
  const [values, setValues] = useState(() => toFormValues(recipe));
  const [announcement, setAnnouncement] = useState('');
  const [failure, setFailure] = useState<SubmissionFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [conflict, setConflict] = useState(false);
  const saving = useRef(false);
  const details = `/recipes/${recipe.id}`;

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
    const outcome = await updateRecipe(recipe.id, form.content, recipe.version);
    saving.current = false;
    setBusy(false);
    if (outcome.ok) {
      void navigate(details, {
        state: { saved: true, ...(listSearch === undefined ? {} : { listSearch }) },
      });
    } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
      onGone();
    } else if (outcome.failure.code === 'RECIPE_VERSION_CONFLICT') {
      // The edits stay on screen until the user chooses to reload.
      setFailure(null);
      setConflict(true);
    } else {
      fail(outcome.failure);
    }
  }

  async function reload() {
    const outcome = await getRecipe(recipe.id);
    if (outcome.ok) {
      setConflict(false);
      onReloaded(outcome.value);
    } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
      onGone();
    } else {
      fail(outcome.failure);
    }
  }

  const errors = failure?.fieldErrors ?? {};
  return (
    <PageShell title={TITLE}>
      <form className="form" noValidate onSubmit={(event) => void save(event)}>
        <FormErrorSummary
          errors={summaryItems(errors, fieldOrder(values))}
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
        {conflict && (
          <div className="notice notice--warning" role="alert">
            <div className="stack">
              <p>This recipe was changed somewhere else.</p>
              <p>Reloading replaces your changes on this screen with the latest version.</p>
              <div className="form__actions">
                <button
                  type="button"
                  className="button button--secondary"
                  onClick={() => void reload()}
                >
                  Reload latest version
                </button>
              </div>
            </div>
          </div>
        )}
        <div className="form__actions">
          <SubmitButton busy={busy} busyLabel="Saving…">
            Save changes
          </SubmitButton>
          <Link
            className="button button--quiet button-link"
            to={details}
            state={listSearch === undefined ? null : { listSearch }}
          >
            Cancel
          </Link>
        </div>
      </form>
    </PageShell>
  );
}
