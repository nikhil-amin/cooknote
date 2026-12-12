import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { AuthContext } from '../../auth/authContext';
import { makeAuth } from '../../test/renderRoute';
import { RecipeUnavailable } from './RecipeUnavailable';

function show(state: unknown = null) {
  render(
    <AuthContext value={makeAuth()}>
      <MemoryRouter initialEntries={[{ pathname: '/recipes/gone', state }]}>
        <RecipeUnavailable />
      </MemoryRouter>
    </AuthContext>,
  );
}

describe('RecipeUnavailable', () => {
  it('goes back to Saved when the recipe was opened from there', () => {
    show({ from: 'saved' });

    expect(screen.getByText(/It may have been made private or deleted\./)).toBeVisible();
    expect(screen.getByRole('link', { name: 'Back to Saved' })).toHaveAttribute('href', '/saved');
    expect(screen.queryByRole('link', { name: 'Back to Explore' })).not.toBeInTheDocument();
  });

  it('goes back to the profile the recipe was opened from', () => {
    show({ fromProfile: 'asha_k' });

    expect(screen.getByRole('link', { name: 'Back to asha_k’s profile' })).toHaveAttribute(
      'href',
      '/cooks/asha_k',
    );
    expect(screen.queryByRole('link', { name: 'Back to Explore' })).not.toBeInTheDocument();
  });

  it.each([null, { from: 'elsewhere' }, { exploreSearch: '?q=dal' }])(
    'otherwise goes back to Explore (%j)',
    (state) => {
      show(state);

      expect(screen.getByRole('link', { name: 'Back to Explore' })).toHaveAttribute(
        'href',
        '/explore',
      );
      expect(screen.queryByRole('link', { name: 'Back to Saved' })).not.toBeInTheDocument();
    },
  );
});
