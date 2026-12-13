import { Link } from 'react-router';
import { EmptyState } from '../../components/EmptyState';

/** RECIPE_NOT_FOUND: unknown, deleted or someone else's recipe (FR-017). */
export function RecipeNotFound({
  message = 'This recipe could not be found.',
}: {
  message?: string;
}) {
  return (
    <EmptyState
      icon="book"
      tone="error"
      action={
        <Link className="button button--secondary button-link" to="/">
          My Recipes
        </Link>
      }
    >
      <p>{message}</p>
    </EmptyState>
  );
}
