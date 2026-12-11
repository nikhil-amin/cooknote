import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { RECIPE_ID } from '../recipes/testData';
import { okResult, problem } from '../submissions/testData';
import { getPublicRecipe, listPublicRecipes } from './exploreApi';
import { card, explorePage, publicRecipe } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

describe('exploreApi', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('asks for the first page without any parameters', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([card()], 'next')));

    await expect(listPublicRecipes({}, null)).resolves.toEqual({
      ok: true,
      value: explorePage([card()], 'next'),
    });
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/recipes');
  });

  it('sends the cursor, and a size other than the default', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([])));

    await listPublicRecipes({ size: 7 }, 'abc');
    await listPublicRecipes({ size: 20 }, 'abc');

    expect(mockedGet).toHaveBeenNthCalledWith(1, '/api/v1/public/recipes?cursor=abc&size=7');
    expect(mockedGet).toHaveBeenNthCalledWith(2, '/api/v1/public/recipes?cursor=abc');
  });

  it('sends the search and classification only when set', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([])));

    await listPublicRecipes({ q: 'butter & ghee', classification: 'NON_VEG' }, 'abc');
    await listPublicRecipes({ q: '', classification: null }, null);

    expect(mockedGet).toHaveBeenNthCalledWith(
      1,
      '/api/v1/public/recipes?q=butter+%26+ghee&classification=NON_VEG&cursor=abc',
    );
    expect(mockedGet).toHaveBeenNthCalledWith(2, '/api/v1/public/recipes');
  });

  it('reports a bad cursor by its field', async () => {
    mockedGet.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'cursor', code: 'INVALID', message: 'Not valid.' }],
      }),
    );

    await expect(listPublicRecipes({}, 'x')).resolves.toMatchObject({
      ok: false,
      failure: { code: 'VALIDATION_FAILED', fieldErrors: { cursor: 'Not valid.' } },
    });
  });

  it('reports a server it cannot reach', async () => {
    mockedGet.mockResolvedValue({ kind: 'unreachable' });

    await expect(listPublicRecipes({}, null)).resolves.toMatchObject({ ok: false });
  });

  it('reads one public recipe', async () => {
    mockedGet.mockResolvedValue(okResult(publicRecipe()));

    await expect(getPublicRecipe(RECIPE_ID)).resolves.toEqual({ ok: true, value: publicRecipe() });
    expect(mockedGet).toHaveBeenCalledWith(`/api/v1/public/recipes/${RECIPE_ID}`);
  });

  it('reports a recipe that is not available by its code', async () => {
    mockedGet.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));

    await expect(getPublicRecipe(RECIPE_ID)).resolves.toMatchObject({
      ok: false,
      failure: { code: 'RECIPE_NOT_FOUND', transient: false },
    });
  });
});
