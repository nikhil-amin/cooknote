import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson, putJson } from '../../api/client';
import { card } from '../explore/testData';
import { RECIPE_ID } from '../recipes/testData';
import { okResult, problem } from '../submissions/testData';
import { getSavedState, listSaved, removeSaved, saveRecipe } from './savedApi';
import { savedPage, savedState } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPut = vi.mocked(putJson);
const mockedDelete = vi.mocked(deleteJson);

const PATH = `/api/v1/bookmarks/${RECIPE_ID}`;
const NO_CONTENT = { kind: 'response', ok: true, status: 204, body: null } as const;

describe('savedApi', () => {
  afterEach(() => {
    vi.resetAllMocks();
  });

  it('reads the saved state of one recipe', async () => {
    mockedGet.mockResolvedValue(okResult(savedState(false)));

    await expect(getSavedState(RECIPE_ID)).resolves.toEqual({ ok: true, value: savedState(false) });
    expect(mockedGet).toHaveBeenCalledWith(PATH);
  });

  it('saves with a PUT and no body', async () => {
    mockedPut.mockResolvedValue(okResult(savedState(true)));

    await expect(saveRecipe(RECIPE_ID)).resolves.toEqual({ ok: true, value: savedState(true) });
    expect(mockedPut).toHaveBeenCalledWith(PATH);
  });

  it.each([
    [404, 'RECIPE_NOT_FOUND'],
    [409, 'BOOKMARK_OWN_RECIPE'],
  ])('reports a refused save (%i %s) by its code', async (status, code) => {
    mockedPut.mockResolvedValue(problem(status, code));

    await expect(saveRecipe(RECIPE_ID)).resolves.toMatchObject({ ok: false, failure: { code } });
  });

  it('removes with a DELETE that answers 204', async () => {
    mockedDelete.mockResolvedValue(NO_CONTENT);

    await expect(removeSaved(RECIPE_ID)).resolves.toEqual({ ok: true, value: null });
    expect(mockedDelete).toHaveBeenCalledWith(PATH);
  });

  it('asks for the first page without parameters, then with the cursor', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([card()], 'next')));

    await expect(listSaved(null)).resolves.toEqual({
      ok: true,
      value: savedPage([card()], 'next'),
    });
    await listSaved('next');

    expect(mockedGet).toHaveBeenNthCalledWith(1, '/api/v1/bookmarks');
    expect(mockedGet).toHaveBeenNthCalledWith(2, '/api/v1/bookmarks?cursor=next');
  });

  it('reports a server it cannot reach', async () => {
    mockedGet.mockResolvedValue({ kind: 'unreachable' });
    mockedPut.mockResolvedValue({ kind: 'unreachable' });
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });

    await expect(getSavedState(RECIPE_ID)).resolves.toMatchObject({ ok: false });
    await expect(saveRecipe(RECIPE_ID)).resolves.toMatchObject({ ok: false });
    await expect(removeSaved(RECIPE_ID)).resolves.toMatchObject({ ok: false });
    await expect(listSaved(null)).resolves.toMatchObject({ ok: false });
  });
});
