const DATE = new Intl.DateTimeFormat('en', { dateStyle: 'long' });

/** "December 11, 2026". */
export function formatDate(instant: string): string {
  return DATE.format(new Date(instant));
}
