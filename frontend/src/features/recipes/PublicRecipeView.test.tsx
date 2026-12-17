import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson, putJson } from '../../api/client';
import { AuthContext } from '../../auth/authContext';
import { makeAuth } from '../../test/renderRoute';
import { photo } from '../../components/photo/testData';
import { publicRecipe } from '../explore/testData';
import { savedState } from '../saved/testData';
import { okResult, problem } from '../submissions/testData';
import { PublicRecipeView } from './PublicRecipeView';
import { RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn() };
});

function show(state: unknown = null, auth = makeAuth(), recipe = publicRecipe()) {
  return render(
    <AuthContext value={auth}>
      <MemoryRouter initialEntries={[{ pathname: `/recipes/${RECIPE_ID}`, state }]}>
        <PublicRecipeView recipe={recipe} />
      </MemoryRouter>
    </AuthContext>,
  );
}

describe('PublicRecipeView', () => {
  beforeEach(() => {
    vi.mocked(getJson).mockResolvedValue(okResult(savedState(false)));
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  it('shows the photo below the heading and creator line when there is one', () => {
    show(null, makeAuth(), publicRecipe({ photo: photo() }));

    const image = screen.getByRole('img', { name: 'Photo of Paneer Butter Masala' });
    expect(image).toHaveAttribute('src', photo().displayUrl);
    const creator = screen.getByRole('link', { name: /view profile/ });
    expect(creator.compareDocumentPosition(image) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('shows the decorative spice cover instead of a photo without one', () => {
    show();

    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.getByTestId('photo-placeholder')).toHaveAttribute('aria-hidden', 'true');
  });

  it('lets a signed-in viewer save it', async () => {
    show();

    expect(await screen.findByRole('button', { name: 'Save Paneer Butter Masala' })).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Log in to save' })).not.toBeInTheDocument();
  });

  it('asks a visitor to log in to save', () => {
    show(null, makeAuth({ status: 'signed-out', username: null }));

    expect(screen.getByRole('link', { name: 'Log in to save' })).toBeVisible();
    expect(screen.queryByRole('button', { name: /^Save/ })).not.toBeInTheDocument();
  });

  it('links the creator’s username to their profile', () => {
    show();

    expect(screen.getByRole('link', { name: 'asha_cooks, view profile' })).toHaveAttribute(
      'href',
      '/cooks/asha_cooks',
    );
  });

  it('goes back to the profile it was opened from', () => {
    show({ fromProfile: 'asha' });

    expect(screen.getByRole('link', { name: 'Back to asha’s profile' })).toHaveAttribute(
      'href',
      '/cooks/asha',
    );
    expect(screen.queryByRole('link', { name: 'Back to Explore' })).not.toBeInTheDocument();
  });

  it('goes back to Saved when opened from there', () => {
    show({ from: 'saved' });

    expect(screen.getByRole('link', { name: 'Back to Saved' })).toHaveAttribute('href', '/saved');
    expect(screen.queryByRole('link', { name: 'Back to Explore' })).not.toBeInTheDocument();
  });

  it('says the recipe is unavailable if it has gone when Save is pressed', async () => {
    vi.mocked(putJson).mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    const user = userEvent.setup();
    show({ from: 'saved' });

    await user.click(await screen.findByRole('button', { name: 'Save Paneer Butter Masala' }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Recipe not available' }),
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'Back to Saved' })).toBeVisible();
  });

  it('shows the recipe with its creator and published date', () => {
    show();

    expect(screen.getByRole('heading', { level: 1, name: 'Paneer Butter Masala' })).toBeVisible();
    expect(screen.getByText(/^by/)).toHaveTextContent('by asha_cooks');
    expect(screen.getByText(/^Published/).querySelector('time')).toHaveAttribute(
      'datetime',
      '2026-12-11T08:00:00Z',
    );
    expect(
      within(screen.getByRole('list', { name: 'Ingredients' }))
        .getAllByRole('listitem')
        .map((item) => item.textContent),
    ).toEqual(['200 g paneer', 'salt']);
    expect(screen.getByRole('list', { name: 'Steps' })).toBeVisible();
  });

  it('offers Share, and nothing only the owner may see or do', () => {
    show();

    expect(screen.getByRole('button', { name: 'Copy link' })).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Make (public|private)/ })).not.toBeInTheDocument();
    expect(screen.queryByText(/^Created/)).not.toBeInTheDocument();
    expect(screen.queryByText(/^Last updated/)).not.toBeInTheDocument();
  });

  it.each([
    [{ exploreSearch: '?q=dal&type=veg' }, '/explore?q=dal&type=veg'],
    [null, '/explore'],
    [{ exploreSearch: 'https://elsewhere.example' }, '/explore'],
  ])('goes back to Explore with the query it came from (%j)', (state, href) => {
    show(state);

    expect(screen.getByRole('link', { name: 'Back to Explore' })).toHaveAttribute('href', href);
  });
});
