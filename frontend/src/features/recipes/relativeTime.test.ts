import { describe, expect, it } from 'vitest';
import { relativeTime } from './relativeTime';

describe('relativeTime', () => {
  const now = new Date('2026-12-10T10:00:00Z').getTime();

  it.each([
    ['2026-12-10T09:59:30Z', '30 seconds ago'],
    ['2026-12-10T09:58:00Z', '2 minutes ago'],
    ['2026-12-10T07:00:00Z', '3 hours ago'],
    ['2026-12-09T10:00:00Z', 'yesterday'],
  ])('says %s as %s', (iso, text) => {
    expect(relativeTime(iso, now)).toBe(text);
  });
});
