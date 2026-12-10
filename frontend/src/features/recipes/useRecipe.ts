import { useEffect, useState } from 'react';
import { getRecipe, type Recipe } from './recipesApi';

export type RecipeLoad =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; recipe: Recipe };

/** Loads one recipe for the details and edit screens. */
export function useRecipe(id: string): RecipeLoad {
  const [result, setResult] = useState<{ id: string; load: RecipeLoad } | null>(null);

  useEffect(() => {
    let cancelled = false;
    void getRecipe(id).then((outcome) => {
      if (cancelled) {
        return;
      }
      let load: RecipeLoad;
      if (outcome.ok) {
        load = { state: 'loaded', recipe: outcome.value };
      } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
        load = { state: 'not-found' };
      } else {
        load = { state: 'error', message: outcome.failure.message ?? '' };
      }
      setResult({ id, load });
    });
    return () => {
      cancelled = true;
    };
  }, [id]);

  return result?.id === id ? result.load : { state: 'loading' };
}
