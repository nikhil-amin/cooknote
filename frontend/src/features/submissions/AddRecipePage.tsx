import { useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { PageShell } from '../../components/PageShell';
import { RecipeEntryForm } from './RecipeEntryForm';
import { type RecipeEntry, submit } from './submissionsApi';
import './submissions.css';

export const ADD_INTRO =
  'Write it the way you cook it. Our AI turns it into a tidy recipe in the background.';
export const ADDED_MESSAGE =
  'Recipe added. It will appear in My Recipes, private, once the AI has reviewed it.';

const EMPTY: RecipeEntry = { title: '', ingredients: '', method: '' };

/** Add Recipe (010 FR-001 to FR-005; contracts/ui-screens.md). */
export function AddRecipePage() {
  const navigate = useNavigate();
  const [entry, setEntry] = useState<RecipeEntry>(EMPTY);
  const [photo, setPhoto] = useState<File | null>(null);

  async function add() {
    const outcome = await submit(entry, photo);
    if (!outcome.ok) {
      // Everything typed, and the chosen photo, stays on screen.
      return outcome.failure;
    }
    void navigate('/', { state: { flash: ADDED_MESSAGE } });
    return null;
  }

  return (
    <PageShell title="Add a recipe" lead={<p className="page__explainer">{ADD_INTRO}</p>}>
      <RecipeEntryForm
        entry={entry}
        onChange={setEntry}
        photo={photo}
        onPhotoChange={setPhoto}
        onSubmit={add}
        submitLabel="Add recipe"
        busyLabel="Adding…"
      >
        <Link className="button button--quiet button-link" to="/">
          Cancel
        </Link>
      </RecipeEntryForm>
    </PageShell>
  );
}
