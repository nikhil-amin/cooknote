import { describe, expect, it } from 'vitest';
import { fromSearchParams, toSearchParams } from './listQuery';

const read = (search: string) => fromSearchParams(new URLSearchParams(search));

describe('listQuery', () => {
  it('reads the defaults from an empty URL', () => {
    expect(read('')).toEqual({ q: '', classification: null, sort: 'updated' });
  });

  it('reads search, type and sort', () => {
    expect(read('q=butter&type=veg&sort=name')).toEqual({
      q: 'butter',
      classification: 'VEG',
      sort: 'name',
    });
    expect(read('type=nonveg&sort=oldest')).toEqual({
      q: '',
      classification: 'NON_VEG',
      sort: 'oldest',
    });
  });

  it.each([
    'type=vegan',
    'type=VEG',
    'sort=rating',
    'sort=updated',
    `q=${'a'.repeat(201)}`,
    'q=a%00b',
  ])('resets the invalid value in %s to its default', (search) => {
    expect(read(search)).toEqual({ q: '', classification: null, sort: 'updated' });
  });

  it('leaves defaults out of the URL', () => {
    expect(toSearchParams({ q: '', classification: null, sort: 'updated' }).toString()).toBe('');
    expect(toSearchParams({ q: '  ', classification: null, sort: 'updated' }).toString()).toBe('');
  });

  it('writes what differs from the defaults', () => {
    expect(
      toSearchParams({ q: ' butter ', classification: 'NON_VEG', sort: 'newest' }).toString(),
    ).toBe('q=butter&type=nonveg&sort=newest');
  });
});
