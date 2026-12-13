import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router';
import { describe, expect, it } from 'vitest';
import { SignedInLayout } from './SignedInLayout';

function show(url: string) {
  return render(
    <MemoryRouter initialEntries={[url]}>
      <Routes>
        <Route element={<SignedInLayout />}>
          <Route path="*" element={<main>Page content</main>} />
        </Route>
      </Routes>
    </MemoryRouter>,
  );
}

const nav = () => screen.getByRole('navigation', { name: 'Main' });

describe('signed-in layout and navigation', () => {
  // 011: Add Recipe is the raised centre action of the phone tab bar, so it comes third.
  it('links to My Recipes, Explore, Add Recipe, Saved and Profile, in that order', () => {
    show('/');

    expect(
      within(nav())
        .getAllByRole('link')
        .map((link) => [link.textContent, link.getAttribute('href')]),
    ).toEqual([
      [expect.stringContaining('My Recipes'), '/'],
      [expect.stringContaining('Explore'), '/explore'],
      [expect.stringContaining('Add Recipe'), '/recipes/new'],
      [expect.stringContaining('Saved'), '/saved'],
      [expect.stringContaining('Profile'), '/profile'],
    ]);
  });

  it('names each link by its words alone; the icons are decorative', () => {
    show('/');

    expect(
      within(nav())
        .getAllByRole('link')
        .map((link) => link.textContent),
    ).toEqual(['My Recipes', 'Explore', 'Add Recipe', 'Saved', 'Profile']);
    for (const icon of nav().querySelectorAll('svg')) {
      expect(icon).toHaveAttribute('aria-hidden', 'true');
    }
  });

  it.each([
    ['/', 'My Recipes'],
    ['/explore', 'Explore'],
    ['/saved', 'Saved'],
    ['/recipes/new', 'Add Recipe'],
    ['/profile', 'Profile'],
    ['/account', 'Profile'],
    ['/account/password', 'Profile'],
    ['/account/delete', 'Profile'],
  ])('marks only the current destination on %s', (url, name) => {
    show(url);

    const current = within(nav())
      .getAllByRole('link')
      .filter((link) => link.getAttribute('aria-current') === 'page');
    expect(current).toHaveLength(1);
    expect(current[0]).toHaveAccessibleName(name);
  });

  it('has a skip link that moves focus to the page content', async () => {
    const user = userEvent.setup();
    show('/');

    await user.tab();
    const skip = screen.getByRole('link', { name: 'Skip to content' });
    expect(skip).toHaveFocus();
    await user.keyboard('{Enter}');

    expect(screen.getByRole('main')).toHaveFocus();
  });
});
