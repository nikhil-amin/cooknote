import type { Role } from './authContext';

/** Routes a user may be sent back to after login (002–007, 009 contracts/ui-screens.md). */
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

/** An unfinished recipe, matched the same way. */
const IN_REVIEW_ROUTE =
  /^\/in-review\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/;

/** Routes with a recipe ID, matched the same way. */
const RECIPE_ROUTE =
  /^\/recipes\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(\/edit)?$/;

/** A public profile, matched by the username rule. */
const PROFILE_ROUTE = /^\/cooks\/[A-Za-z0-9_]{3,30}$/;

/** Explore, with or without its search and filter. */
const EXPLORE_ROUTE = /^\/explore(\?[^#]*)?$/;

/** The administration routes, by shape; the list may carry its status filter. */
const ADMIN_ROUTE =
  /^\/admin(\/password|\/submissions(\?status=[A-Z_]+|\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})?)?$/;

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
    ADMIN_ROUTE.test(value) ||
    SUBMISSION_ROUTE.test(value) ||
    IN_REVIEW_ROUTE.test(value) ||
    RECIPE_ROUTE.test(value) ||
    EXPLORE_ROUTE.test(value) ||
    PROFILE_ROUTE.test(value);
  return allowed ? value : '/';
}

/**
 * Where a signed-in account goes after login. An administrator has only the administration area
 * (009 research R4); a user sent back to it is told there that they have no access.
 */
export function landingPath(role: Role | null, returnTo: string | null): string {
  const target = safeReturnTo(returnTo);
  if (role !== 'ADMIN') {
    return target;
  }
  return ADMIN_ROUTE.test(target) ? target : '/admin';
}
