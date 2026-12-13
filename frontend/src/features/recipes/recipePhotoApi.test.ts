import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, putMultipart } from '../../api/client';
import { photo } from '../../components/photo/testData';
import { okResult, problem } from '../submissions/testData';
import { removeRecipePhoto, setRecipePhoto } from './recipePhotoApi';
import { RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn(), putMultipart: vi.fn() };
});

const mockedPut = vi.mocked(putMultipart);
const mockedDelete = vi.mocked(deleteJson);

describe('recipePhotoApi', () => {
  afterEach(() => {
    mockedPut.mockReset();
    mockedDelete.mockReset();
  });

  it('sends the file as the photo part and answers the change', async () => {
    const change = { photo: photo(), updatedAt: '2026-12-12T10:00:00Z' };
    mockedPut.mockResolvedValue(okResult(change));
    const file = new File(['x'], 'dish.jpg', { type: 'image/jpeg' });

    const outcome = await setRecipePhoto(RECIPE_ID, file);

    expect(outcome).toEqual({ ok: true, value: change });
    expect(mockedPut.mock.calls[0]?.[0]).toBe(`/api/v1/recipes/${RECIPE_ID}/photo`);
    expect(mockedPut.mock.calls[0]?.[1].get('photo')).toBe(file);
  });

  it('maps a rejected photo to its code', async () => {
    mockedPut.mockResolvedValue(problem(415, 'PHOTO_UNSUPPORTED_TYPE'));

    const outcome = await setRecipePhoto(RECIPE_ID, new File(['x'], 'a.jpg'));

    expect(outcome.ok).toBe(false);
    expect(!outcome.ok && outcome.failure.code).toBe('PHOTO_UNSUPPORTED_TYPE');
    expect(!outcome.ok && outcome.failure.transient).toBe(false);
  });

  it('treats an unreachable server as transient', async () => {
    mockedPut.mockResolvedValue({ kind: 'unreachable' });

    const outcome = await setRecipePhoto(RECIPE_ID, new File(['x'], 'a.jpg'));

    expect(!outcome.ok && outcome.failure.transient).toBe(true);
  });

  it('removes the photo', async () => {
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });

    expect(await removeRecipePhoto(RECIPE_ID)).toEqual({ ok: true, value: null });
    expect(mockedDelete).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}/photo`);
  });
});
