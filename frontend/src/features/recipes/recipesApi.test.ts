import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson, putJson } from '../../api/client';
import { okResult, problem } from '../submissions/testData';
import { deleteRecipe, getRecipe, listRecipes, setVisibility, updateRecipe } from './recipesApi';
import { page, recipe, RECIPE_ID, summary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPut = vi.mocked(putJson);
const mockedDelete = vi.mocked(deleteJson);
const DEFAULT = { q: '', classification: null, sort: 'updated' } as const;

describe('recipesApi', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPut.mockReset();
    mockedDelete.mockReset();
  });

  it('changes visibility with a PUT, which carries the CSRF header', async () => {
    const changed = { id: RECIPE_ID, visibility: 'PUBLIC', publishedAt: '2026-12-11T08:00:00Z' };
    mockedPut.mockResolvedValue(okResult(changed));

    await expect(setVisibility(RECIPE_ID, 'PUBLIC')).resolves.toEqual({ ok: true, value: changed });
    expect(mockedPut).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}/visibility`, {
      visibility: 'PUBLIC',
    });
  });

  it.each([
    [400, 'VALIDATION_FAILED'],
    [404, 'RECIPE_NOT_FOUND'],
  ])('reports %i %s from a visibility change', async (status, code) => {
    mockedPut.mockResolvedValue(problem(status, code));

    await expect(setVisibility(RECIPE_ID, 'PRIVATE')).resolves.toMatchObject({
      ok: false,
      failure: { code },
    });
  });

  it('reads one recipe', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));

    await expect(getRecipe(RECIPE_ID)).resolves.toEqual({ ok: true, value: recipe() });
    expect(mockedGet).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`);
  });

  it('lists with only paging for the default query', async () => {
    mockedGet.mockResolvedValue(okResult(page([summary()])));

    await listRecipes(DEFAULT, 2);

    expect(mockedGet).toHaveBeenCalledWith('/api/v1/recipes?page=2&size=20');
  });

  it('sends search, classification and sort', async () => {
    mockedGet.mockResolvedValue(okResult(page([])));

    await listRecipes({ q: 'butter & ghee', classification: 'NON_VEG', sort: 'name' }, 0);

    expect(mockedGet).toHaveBeenCalledWith(
      '/api/v1/recipes?q=butter+%26+ghee&classification=NON_VEG&sort=name&page=0&size=20',
    );
  });

  it.each([
    [404, 'RECIPE_NOT_FOUND'],
    [409, 'RECIPE_VERSION_CONFLICT'],
  ])('reports %i %s by its code', async (status, code) => {
    mockedGet.mockResolvedValue(problem(status, code));

    const outcome = await getRecipe(RECIPE_ID);

    expect(outcome).toMatchObject({ ok: false, failure: { code, transient: false } });
  });

  it('maps error paths to field ids', async () => {
    mockedPut.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'ingredients[1].name', code: 'REQUIRED', message: 'Required.' }],
      }),
    );

    const outcome = await updateRecipe(RECIPE_ID, recipe(), 3);

    expect(outcome).toMatchObject({
      ok: false,
      failure: { fieldErrors: { 'ingredients-1-name': 'Required.' } },
    });
  });

  it('sends the content with the version when updating', async () => {
    mockedPut.mockResolvedValue(okResult(recipe({ version: 4 })));
    const content = {
      name: 'Dal',
      classification: 'VEG' as const,
      ingredients: [{ name: 'dal', quantity: null, unit: null }],
      steps: ['Boil.'],
      prepMinutes: null,
      cookMinutes: 20,
      servings: null,
    };

    const outcome = await updateRecipe(RECIPE_ID, content, 3);

    expect(mockedPut).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`, {
      ...content,
      version: 3,
    });
    expect(outcome.ok).toBe(true);
  });

  it('deletes, treating 204 as success', async () => {
    mockedDelete.mockResolvedValue(okResult(null, 204));

    await expect(deleteRecipe(RECIPE_ID)).resolves.toEqual({ ok: true, value: null });
    expect(mockedDelete).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`);
  });
});
