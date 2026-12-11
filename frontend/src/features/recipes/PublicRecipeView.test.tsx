import { render, screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { publicRecipe } from '../explore/testData';
import { PublicRecipeView } from './PublicRecipeView';
import { RECIPE_ID } from './testData';

function show(state: unknown = null) {
  return render(
    <MemoryRouter initialEntries={[{ pathname: `/recipes/${RECIPE_ID}`, state }]}>
      <PublicRecipeView recipe={publicRecipe()} />
    </MemoryRouter>,
  );
}

describe('PublicRecipeView', () => {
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
