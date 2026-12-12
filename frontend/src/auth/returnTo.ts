/** Routes a user may be sent back to after login (002–007 contracts/ui-screens.md). */
const ALLOWED = new Set([
  '/',
  '/account',
  '/account/password',
  '/account/delete',
  '/status',
  '/recipes/new',
  '/submissions',
  '/saved',
  '/profile',
]);

/** Routes with a submission ID, matched by shape only: a lower-case or upper-case UUID. */
const SUBMISSION_ROUTE =
  /^\/submissions\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(\/review)?$/;

/** Routes with a recipe ID, matched the same way. */
const RECIPE_ROUTE =
  /^\/recipes\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(\/edit)?$/;

/** A public profile, matched by the username rule. */
const PROFILE_ROUTE = /^\/cooks\/[A-Za-z0-9_]{3,30}$/;

/** Explore, with or without its search and filter. */
const EXPLORE_ROUTE = /^\/explore(\?[^#]*)?$/;

/**
 * Returns `value` only if it is one of the app's own routes; anything else (other sites,
 * protocol-relative URLs, unknown paths) becomes `/`, which prevents open redirects (FR-030).
 */
export function safeReturnTo(value: string | null | undefined): string {
  if (value === null || value === undefined) {
    return '/';
  }
  const allowed =
    ALLOWED.has(value) ||
    SUBMISSION_ROUTE.test(value) ||
    RECIPE_ROUTE.test(value) ||
    EXPLORE_ROUTE.test(value) ||
    PROFILE_ROUTE.test(value);
  return allowed ? value : '/';
}
