import { useEffect, useState } from 'react';
import { useParams } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';
import { getPublicRecipe, type PublicRecipe } from '../explore/exploreApi';
import { PublicRecipeView } from './PublicRecipeView';
import { RecipeDetailsPage } from './RecipeDetailsPage';
import { RecipeUnavailable } from './RecipeUnavailable';

/**
 * The one address of a recipe (BR-02, 005 research R10). Its owner gets the details screen;
 * everyone else gets the public view, if the recipe is public.
 */
export function RecipePage() {
  const { id = '' } = useParams();
  const signedIn = useAuth().role === 'USER';
  const publicRecipe = <PublicRecipeLoader key={id} id={id} />;

  return signedIn ? <RecipeDetailsPage key={id} notFound={publicRecipe} /> : publicRecipe;
}

type Load =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; recipe: PublicRecipe };

function PublicRecipeLoader({ id }: { id: string }) {
  const [load, setLoad] = useState<Load>({ state: 'loading' });

  useEffect(() => {
    let cancelled = false;
    void getPublicRecipe(id).then((outcome) => {
      if (cancelled) {
        return;
      }
      if (outcome.ok) {
        setLoad({ state: 'loaded', recipe: outcome.value });
      } else if (outcome.failure.code === 'RECIPE_NOT_FOUND') {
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
    return <PublicRecipeView recipe={load.recipe} />;
  }
  if (load.state === 'not-found') {
    return <RecipeUnavailable />;
  }
  return (
    <PageShell title="Recipe" wide>
      {load.state === 'loading' ? (
        <p className="loading-line" role="status">
          Loading…
        </p>
      ) : (
        <EmptyState icon="alert" tone="error">
          <p>{load.message}</p>
        </EmptyState>
      )}
    </PageShell>
  );
}
