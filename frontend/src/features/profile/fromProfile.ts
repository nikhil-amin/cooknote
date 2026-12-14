/** The username rule of the server: what a profile address can hold. */
const USERNAME = /^[A-Za-z0-9_]{3,30}$/;

export function isUsername(value: string): boolean {
  return USERNAME.test(value);
}

/** Navigation state that tells the recipe screen which profile it was opened from. */
export function fromProfile(username: string) {
  return { fromProfile: username };
}

/** The profile the screen was reached from, so its way back leads there. */
export function openedFromProfile(state: unknown): string | null {
  const value = (state as { fromProfile?: unknown } | null | undefined)?.fromProfile;
  return typeof value === 'string' && isUsername(value) ? value : null;
}
