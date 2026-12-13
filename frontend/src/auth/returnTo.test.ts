import { describe, expect, it } from 'vitest';
import { landingPath, safeReturnTo } from './returnTo';

describe('safeReturnTo', () => {
  it.each([
    '/',
    '/account',
    '/account/password',
    '/account/delete',
    '/status',
    '/recipes/new',
    '/submissions',
    '/saved',
    '/profile',
    '/cooks/asha_k',
    '/explore',
    '/explore?q=x&type=veg',
    '/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    '/in-review/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    '/submissions/6F1C2A3B-0D4E-4F5A-8B6C-7D8E9F0A1B2C/review',
    '/recipes/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    '/recipes/6F1C2A3B-0D4E-4F5A-8B6C-7D8E9F0A1B2C/edit',
  ])('accepts the app route %s', (route) => {
    expect(safeReturnTo(route)).toBe(route);
  });

  it.each([
    '//evil.com',
    'https://evil.com/account',
    'http://localhost:5173/account',
    '/unknown',
    '/saved/../admin',
    '/savedrecipes',
    '/profile/asha',
    '/cooks',
    '/cooks/',
    '/cooks/a',
    '/cooks/a-b',
    '/cooks/asha/x',
    '//cooks/asha',
    '/explore/../admin',
    '/explorer',
    '/explore#top',
    '//explore',
    'https://evil.com/explore?q=x',
    '/login',
    '/register',
    '/account/../admin',
    'javascript:alert(1)',
    '/submissions/not-a-uuid',
    '/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c/edit',
    '/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c/review/../../admin',
    '/recipes',
    '/recipes/not-a-uuid',
    '/recipes/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c/review',
    '/recipes/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c/edit/../../admin',
    '',
  ])('rejects %s', (value) => {
    expect(safeReturnTo(value)).toBe('/');
  });

  it('falls back to / when missing', () => {
    expect(safeReturnTo(null)).toBe('/');
    expect(safeReturnTo(undefined)).toBe('/');
  });
});

describe('safeReturnTo for the admin area (009)', () => {
  it.each([
    '/admin',
    '/admin/password',
    '/admin/submissions',
    '/admin/submissions?status=FAILED',
    '/admin/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
  ])('accepts %s', (route) => {
    expect(safeReturnTo(route)).toBe(route);
  });

  it.each([
    '/admin/',
    '/admin/users',
    '/admin/submissions?status=FAILED&x=1',
    '/admin/submissions?next=//evil.com',
    '/admin/submissions/not-a-uuid',
    '/admin/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c/retry',
    '/admin/../account',
    '//admin',
  ])('rejects %s', (value) => {
    expect(safeReturnTo(value)).toBe('/');
  });
});

describe('landingPath', () => {
  it.each([
    ['ADMIN', null, '/admin'],
    ['ADMIN', '/admin/submissions?status=FAILED', '/admin/submissions?status=FAILED'],
    ['ADMIN', '/account', '/admin'],
    ['ADMIN', '/', '/admin'],
    ['USER', null, '/'],
    ['USER', '/account', '/account'],
    ['USER', '/admin', '/admin'],
  ] as const)('sends %s with returnTo %s to %s', (role, returnTo, expected) => {
    expect(landingPath(role, returnTo)).toBe(expected);
  });
});
