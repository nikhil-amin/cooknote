function count(value: number, unit: string): string {
  return `${String(value)} ${unit}${value === 1 ? '' : 's'}`;
}

/** "45 minutes", "1 hour 30 minutes", or "Not specified" for null (FR-008). */
export function formatMinutes(minutes: number | null): string {
  if (minutes === null) {
    return 'Not specified';
  }
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) {
    return count(rest, 'minute');
  }
  return rest === 0 ? count(hours, 'hour') : `${count(hours, 'hour')} ${count(rest, 'minute')}`;
}
