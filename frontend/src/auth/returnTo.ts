/** Routes a user may be sent back to after login (002 and 003 contracts/ui-screens.md). */
const ALLOWED = new Set([
  '/',
  '/account',
  '/account/password',
  '/account/delete',
  '/status',
  '/recipes/new',
  '/submissions',
]);

/** Routes with a submission ID, matched by shape only: a lower-case or upper-case UUID. */
const SUBMISSION_ROUTE =
  /^\/submissions\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(\/review)?$/;

/**
 * Returns `value` only if it is one of the app's own routes; anything else (other sites,
 * protocol-relative URLs, unknown paths) becomes `/`, which prevents open redirects (FR-030).
 */
export function safeReturnTo(value: string | null | undefined): string {
  if (value === null || value === undefined) {
    return '/';
  }
  return ALLOWED.has(value) || SUBMISSION_ROUTE.test(value) ? value : '/';
}
