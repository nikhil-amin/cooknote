/** Routes a user may be sent back to after login (contracts/ui-screens.md). */
const ALLOWED = new Set(['/', '/account', '/account/password', '/account/delete', '/status']);

/**
 * Returns `value` only if it is one of the app's own routes; anything else (other sites,
 * protocol-relative URLs, unknown paths) becomes `/`, which prevents open redirects (FR-030).
 */
export function safeReturnTo(value: string | null | undefined): string {
  return value !== null && value !== undefined && ALLOWED.has(value) ? value : '/';
}
