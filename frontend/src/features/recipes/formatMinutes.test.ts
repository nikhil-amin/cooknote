import { describe, expect, it } from 'vitest';
import { formatMinutes } from './formatMinutes';

describe('formatMinutes', () => {
  it.each([
    [null, 'Not specified'],
    [0, '0 minutes'],
    [1, '1 minute'],
    [45, '45 minutes'],
    [60, '1 hour'],
    [61, '1 hour 1 minute'],
    [90, '1 hour 30 minutes'],
    [120, '2 hours'],
  ])('formats %s as %s', (minutes, text) => {
    expect(formatMinutes(minutes)).toBe(text);
  });
});
