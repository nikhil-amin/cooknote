import { describe, expect, it } from 'vitest';
import { safeReturnTo } from './returnTo';

describe('safeReturnTo', () => {
  it.each(['/', '/account', '/account/password', '/account/delete', '/status'])(
    'accepts the app route %s',
    (route) => {
      expect(safeReturnTo(route)).toBe(route);
    },
  );

  it.each([
    '//evil.com',
    'https://evil.com/account',
    'http://localhost:5173/account',
    '/unknown',
    '/login',
    '/register',
    '/account/../admin',
    'javascript:alert(1)',
    '',
  ])('rejects %s', (value) => {
    expect(safeReturnTo(value)).toBe('/');
  });

  it('falls back to / when missing', () => {
    expect(safeReturnTo(null)).toBe('/');
    expect(safeReturnTo(undefined)).toBe('/');
  });
});
