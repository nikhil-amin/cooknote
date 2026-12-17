import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { putJson } from '../../api/client';
import { okResult } from '../submissions/testData';
import { RecipeCard } from './RecipeCard';
import type { RecipeVisibility } from './recipesApi';
import { summary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, putJson: vi.fn() };
});

const mockedPut = vi.mocked(putJson);

/** Keeps the visibility in state, as My Recipes does. */
function Card() {
  const [visibility, setVisibility] = useState<RecipeVisibility>('PRIVATE');
  return (
    <MemoryRouter>
      <ul>
        <RecipeCard
          recipe={summary({ visibility })}
          listSearch=""
          onVisibilityChange={setVisibility}
        />
      </ul>
    </MemoryRouter>
  );
}

describe('RecipeCard', () => {
  afterEach(() => {
    mockedPut.mockReset();
  });

  it('shows the recipe name as a link and a decorative spice cover', () => {
    render(<Card />);

    expect(screen.getByRole('link', { name: 'Paneer Butter Masala' })).toBeVisible();
    expect(screen.getByTestId('photo-placeholder')).toHaveAttribute('aria-hidden', 'true');
  });

  it('sprinkles salt over the card when it is published', async () => {
    mockedPut.mockResolvedValue(okResult({ visibility: 'PUBLIC', publishedAt: null }));
    const user = userEvent.setup();
    render(<Card />);

    expect(screen.queryByTestId('salt-shower')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Private: Paneer Butter Masala' }));

    expect(await screen.findByTestId('salt-shower')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Public: Paneer Butter Masala' })).toBeVisible();
  });
});
