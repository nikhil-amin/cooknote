import { describe, expect, it } from 'vitest';
import { fromSearchParams, toSearchParams } from './exploreQuery';

const read = (url: string) => fromSearchParams(new URLSearchParams(url));

describe('exploreQuery', () => {
  it.each([
    ['', { q: '', classification: null }],
    ['q=dal', { q: 'dal', classification: null }],
    ['type=veg', { q: '', classification: 'VEG' }],
    ['q=butter&type=nonveg', { q: 'butter', classification: 'NON_VEG' }],
  ] as const)('reads and writes "%s"', (url, query) => {
    expect(read(url)).toEqual(query);
    expect(toSearchParams(query).toString()).toBe(url);
  });

  it.each(['type=vegan', 'type=VEG', 'sort=name', `q=${'x'.repeat(201)}`, 'q=%00'])(
    'falls back to the default for "%s"',
    (url) => {
      expect(read(url)).toEqual({ q: '', classification: null });
    },
  );

  it('trims the search and leaves an empty one out', () => {
    expect(read('q=%20dal%20').q).toBe('dal');
    expect(toSearchParams({ q: '   ', classification: null }).toString()).toBe('');
  });
});
