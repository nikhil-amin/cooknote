import { Link } from 'react-router';

/** RECIPE_NOT_FOUND: unknown, deleted or someone else's recipe (FR-017). */
export function RecipeNotFound({
  message = 'This recipe could not be found.',
}: {
  message?: string;
}) {
  return (
    <div className="stack">
      <p className="notice notice--warning">{message}</p>
      <p>
        <Link className="nav-link" to="/">
          My Recipes
        </Link>
      </p>
    </div>
  );
}
