import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { describe, expect, it, vi } from 'vitest';
import { expectCardPhoto, photo } from '../../components/photo/testData';
import { card } from '../explore/testData';
import { SavedCard } from './SavedCard';

function Probe() {
  const location = useLocation();
  return <output data-testid="state">{JSON.stringify(location.state)}</output>;
}

function show(props: Partial<Parameters<typeof SavedCard>[0]> = {}) {
  const onRemove = vi.fn();
  render(
    <MemoryRouter>
      <Routes>
        <Route
          path="/"
          element={
            <ul>
              <SavedCard recipe={card({ id: 'a' })} busy={false} onRemove={onRemove} {...props} />
            </ul>
          }
        />
        <Route path="/recipes/:id" element={<Probe />} />
      </Routes>
    </MemoryRouter>,
  );
  return { onRemove };
}

const remove = () =>
  screen.getByRole('button', { name: 'Remove from Saved: Paneer Butter Masala' });

describe('SavedCard', () => {
  it('shows the name as a link, the type in words, total time and creator', () => {
    show();

    expect(screen.getByRole('link', { name: 'Paneer Butter Masala' })).toHaveAttribute(
      'href',
      '/recipes/a',
    );
    const item = screen.getByRole('listitem');
    expect(item).toHaveTextContent('Veg');
    expect(item).toHaveTextContent('Total 30 min');
    expect(item).toHaveTextContent('by asha_cooks');
    expect(remove()).toHaveTextContent('Remove from Saved');
  });

  it('shows the thumbnail, or the placeholder without a photo (008)', () => {
    show({ recipe: card({ id: 'a', photo: photo() }) });
    expectCardPhoto(screen.getByRole('listitem'), photo());
  });

  it('shows the placeholder without a photo (008)', () => {
    show();
    expectCardPhoto(screen.getByRole('listitem'), null);
  });

  it('says when there is no total time', () => {
    show({ recipe: card({ totalMinutes: null }) });

    expect(screen.getByText('Total time not specified')).toBeVisible();
  });

  it('tells the recipe screen it was opened from Saved', async () => {
    const user = userEvent.setup();
    show();

    await user.click(screen.getByRole('link', { name: 'Paneer Butter Masala' }));

    expect(screen.getByTestId('state')).toHaveTextContent(JSON.stringify({ from: 'saved' }));
  });

  it('asks to remove', async () => {
    const user = userEvent.setup();
    const { onRemove } = show();

    await user.click(remove());

    expect(onRemove).toHaveBeenCalledTimes(1);
  });

  it('ignores presses while removing', async () => {
    const user = userEvent.setup();
    const { onRemove } = show({ busy: true });

    await user.click(remove());

    expect(remove()).toHaveAttribute('aria-disabled', 'true');
    expect(onRemove).not.toHaveBeenCalled();
  });

  it('shows why removing failed', () => {
    show({ error: 'It did not work.' });

    expect(screen.getByRole('alert')).toHaveTextContent('It did not work.');
  });
});
