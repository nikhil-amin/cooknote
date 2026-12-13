import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { EmptyState } from './EmptyState';

describe('EmptyState', () => {
  it('shows the title as a heading and the text', () => {
    render(
      <EmptyState icon="book" title="No saved recipes yet">
        Save recipes from Explore.
      </EmptyState>,
    );

    expect(screen.getByRole('heading', { level: 2, name: 'No saved recipes yet' })).toBeVisible();
    expect(screen.getByText('Save recipes from Explore.')).toBeVisible();
  });

  it('can use another heading level', () => {
    render(<EmptyState icon="alert" title="Nothing here" headingLevel={3} />);

    expect(screen.getByRole('heading', { level: 3, name: 'Nothing here' })).toBeVisible();
  });

  it('shows its action, a link or a button', () => {
    render(
      <MemoryRouter>
        <EmptyState
          icon="compass"
          title="Nothing shared"
          action={<a href="/explore">Go to Explore</a>}
        />
        <EmptyState
          icon="search"
          title="No results"
          action={<button type="button">Clear search</button>}
        />
      </MemoryRouter>,
    );

    expect(screen.getByRole('link', { name: 'Go to Explore' })).toHaveAttribute('href', '/explore');
    expect(screen.getByRole('button', { name: 'Clear search' })).toBeVisible();
  });

  it('can show its message without a heading', () => {
    render(<EmptyState icon="book">You haven’t saved any recipes yet.</EmptyState>);

    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
    expect(screen.getByText('You haven’t saved any recipes yet.')).toBeVisible();
  });
});
