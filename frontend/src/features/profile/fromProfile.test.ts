import { describe, expect, it } from 'vitest';
import { fromProfile, openedFromProfile } from './fromProfile';

describe('fromProfile', () => {
  it('carries the profile the recipe was opened from', () => {
    expect(openedFromProfile(fromProfile('asha_k'))).toBe('asha_k');
  });

  it.each([
    null,
    undefined,
    {},
    { fromProfile: 7 },
    { fromProfile: 'a' },
    { fromProfile: '../admin' },
    { from: 'saved' },
  ])('ignores %j', (state) => {
    expect(openedFromProfile(state)).toBeNull();
  });
});
