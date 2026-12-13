import { useState } from 'react';
import { MakePrivateDialog } from './MakePrivateDialog';
import { type RecipeVisibility, setVisibility } from './recipesApi';

/**
 * Public or Private on a recipe card (010 FR-011, contracts/ui-screens.md). Publishing happens at
 * once; making private asks first, because it removes the recipe from others' Saved collections
 * (FR-PUB-05).
 */
export function VisibilitySwitch({
  recipeId,
  name,
  visibility,
  onChange,
}: {
  recipeId: string;
  name: string;
  visibility: RecipeVisibility;
  onChange: (visibility: RecipeVisibility) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const isPublic = visibility === 'PUBLIC';

  async function makePublic() {
    setBusy(true);
    setError(null);
    const outcome = await setVisibility(recipeId, 'PUBLIC');
    setBusy(false);
    if (outcome.ok) {
      onChange(outcome.value.visibility);
    } else {
      setError(
        outcome.failure.code === 'RECIPE_NOT_FOUND'
          ? 'This recipe no longer exists.'
          : (outcome.failure.message ?? null),
      );
    }
  }

  return (
    <div className="visibility-switch">
      {/* One button in both states, so focus stays on it after a change. */}
      <MakePrivateDialog
        recipeId={recipeId}
        onMadePrivate={(change) => {
          setError(null);
          onChange(change.visibility);
        }}
        trigger={{
          label: isPublic ? 'Public' : 'Private',
          icon: isPublic ? 'globe' : 'lock',
          className: isPublic
            ? 'button button--secondary visibility-switch__button visibility-switch__button--public'
            : 'button button--secondary visibility-switch__button',
          // Starts with the visible word, as WCAG 2.5.3 asks.
          accessibleName: `${isPublic ? 'Public' : 'Private'}: ${name}`,
          onClick: (openDialog) => {
            if (isPublic) {
              openDialog();
            } else if (!busy) {
              void makePublic();
            }
          },
        }}
      />
      {error !== null && (
        <p className="notice notice--warning" role="alert">
          {error}
        </p>
      )}
    </div>
  );
}
