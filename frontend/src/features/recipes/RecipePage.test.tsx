import { screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { publicRecipe } from '../explore/testData';
import { savedState } from '../saved/testData';
import { okResult, problem } from '../submissions/testData';
import { RecipePage } from './RecipePage';
import { recipe, RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const OWNER_PATH = `/api/v1/recipes/${RECIPE_ID}`;
const PUBLIC_PATH = `/api/v1/public/recipes/${RECIPE_ID}`;
const SAVED_PATH = `/api/v1/bookmarks/${RECIPE_ID}`;
const NOT_FOUND = problem(404, 'RECIPE_NOT_FOUND');

/** What each endpoint answers. */
function answer(owner: unknown, open: unknown) {
  mockedGet.mockImplementation((path) =>
    Promise.resolve(
      (path === OWNER_PATH
        ? owner
        : path === SAVED_PATH
          ? okResult(savedState(false))
          : open) as never,
    ),
  );
}

const SIGNED_OUT = makeAuth({ status: 'signed-out', username: null });

function show(auth = makeAuth()) {
  renderRoute(<RecipePage />, { path: '/recipes/:id', url: `/recipes/${RECIPE_ID}`, auth });
}

const asked = () => mockedGet.mock.calls.map(([path]) => path);

describe('RecipePage', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('shows the owner their recipe with its controls', async () => {
    answer(okResult(recipe()), NOT_FOUND);
    show();

    expect(await screen.findByRole('link', { name: 'Edit' })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Delete' })).toBeVisible();
    // The owner is never offered Save (006 FR-005).
    expect(screen.queryByRole('button', { name: /^Save/ })).not.toBeInTheDocument();
    expect(screen.getByRole('region', { name: 'Visibility' })).toBeVisible();
    expect(asked()).toEqual([OWNER_PATH]);
  });

  it('shows the public view to a signed-in user who is not the owner', async () => {
    answer(NOT_FOUND, okResult(publicRecipe()));
    show();

    expect(await screen.findByText(/^by/)).toHaveTextContent('by asha_cooks');
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument();
    expect(await screen.findByRole('button', { name: /^Save/ })).toBeVisible();
    expect(asked()).toEqual([OWNER_PATH, PUBLIC_PATH, SAVED_PATH]);
  });

  it('asks only the public endpoint when signed out', async () => {
    answer(NOT_FOUND, okResult(publicRecipe()));
    show(SIGNED_OUT);

    expect(await screen.findByText(/^by/)).toHaveTextContent('by asha_cooks');
    expect(asked()).toEqual([PUBLIC_PATH]);
  });

  it.each([
    ['a signed-in user', makeAuth(), true],
    ['a visitor', SIGNED_OUT, false],
  ])('tells %s that a recipe is not available', async (_, auth, signedIn) => {
    answer(NOT_FOUND, NOT_FOUND);
    show(auth);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Recipe not available' }),
    ).toBeVisible();
    expect(screen.getByText(/It may have been made private or deleted\./)).toBeVisible();
    expect(screen.getByRole('link', { name: 'Back to Explore' })).toHaveAttribute(
      'href',
      '/explore',
    );
    expect(screen.queryByRole('link', { name: 'My Recipes' }) !== null).toBe(signedIn);
  });

  it('explains when the recipe cannot be loaded', async () => {
    answer(NOT_FOUND, { kind: 'unreachable' });
    show(SIGNED_OUT);

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
  });
});
