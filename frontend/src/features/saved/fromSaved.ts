/** Navigation state that tells the recipe screen it was opened from Saved. */
export const FROM_SAVED = { from: 'saved' } as const;

/** Whether the screen was reached from Saved, so its way back leads there (006 FR-010). */
export function openedFromSaved(state: unknown): boolean {
  return (state as { from?: unknown } | null)?.from === FROM_SAVED.from;
}
