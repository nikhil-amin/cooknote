import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { card } from '../explore/testData';
import { okResult, problem } from '../submissions/testData';
import { getProfile, listProfileRecipes } from './profileApi';
import { profileRecipes, profileSummary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

describe('profileApi', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('reads a profile summary', async () => {
    mockedGet.mockResolvedValue(okResult(profileSummary()));

    await expect(getProfile('asha_cooks')).resolves.toEqual({
      kind: 'ok',
      value: profileSummary(),
    });
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/asha_cooks');
  });

  it('encodes the username in the address', async () => {
    mockedGet.mockResolvedValue(okResult(profileSummary()));

    await getProfile('a/b?c');

    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/a%2Fb%3Fc');
  });

  it('reads a page of recipes, sending the cursor when there is one', async () => {
    mockedGet.mockResolvedValue(okResult(profileRecipes([card()], 'next')));

    await expect(listProfileRecipes('asha_cooks')).resolves.toEqual({
      kind: 'ok',
      value: profileRecipes([card()], 'next'),
    });
    await listProfileRecipes('asha_cooks', 'a b');

    expect(mockedGet).toHaveBeenNthCalledWith(1, '/api/v1/public/profiles/asha_cooks/recipes');
    expect(mockedGet).toHaveBeenNthCalledWith(
      2,
      '/api/v1/public/profiles/asha_cooks/recipes?cursor=a+b',
    );
  });

  it('reports a missing profile as not found', async () => {
    mockedGet.mockResolvedValue(problem(404, 'PROFILE_NOT_FOUND'));

    await expect(getProfile('nobody')).resolves.toEqual({ kind: 'not-found' });
    await expect(listProfileRecipes('nobody')).resolves.toEqual({ kind: 'not-found' });
  });

  it('reports a bad cursor by its field', async () => {
    mockedGet.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'cursor', code: 'INVALID', message: 'Not valid.' }],
      }),
    );

    await expect(listProfileRecipes('asha_cooks', 'x')).resolves.toMatchObject({
      kind: 'error',
      failure: { code: 'VALIDATION_FAILED', fieldErrors: { cursor: 'Not valid.' } },
    });
  });

  it('reports a server it cannot reach', async () => {
    mockedGet.mockResolvedValue({ kind: 'unreachable' });

    await expect(getProfile('asha_cooks')).resolves.toMatchObject({ kind: 'error' });
  });
});
