import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router';
import { describe, expect, it } from 'vitest';
import { AuthContext } from '../auth/authContext';
import { makeAuth } from '../test/renderRoute';
import { PublicLayout } from './PublicLayout';

function show(url: string) {
  return render(
    <AuthContext value={makeAuth({ status: 'signed-out', username: null })}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route element={<PublicLayout />}>
            <Route path="*" element={<main>Page content</main>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  );
}

const nav = () => screen.getByRole('navigation', { name: 'Main' });

describe('layout for visitors', () => {
  it('has CookNote leading to Explore, then Explore, Log in and Register', () => {
    show('/explore');

    const header = screen.getByRole('banner');
    expect(within(header).getByRole('link', { name: 'CookNote' })).toHaveAttribute(
      'href',
      '/explore',
    );
    expect(
      within(nav())
        .getAllByRole('link')
        .map((link) => link.textContent),
    ).toEqual(['Explore', 'Log in', 'Register']);
    expect(within(nav()).getByRole('link', { name: 'Explore' })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(within(nav()).getByRole('link', { name: 'Register' })).toHaveAttribute(
      'href',
      '/register',
    );
  });

  it.each([
    ['/explore?q=dal&type=veg', '/login?returnTo=%2Fexplore%3Fq%3Ddal%26type%3Dveg'],
    [
      '/recipes/0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
      '/login?returnTo=%2Frecipes%2F0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    ],
  ])('brings the visitor back to %s after logging in', (url, href) => {
    show(url);

    expect(within(nav()).getByRole('link', { name: 'Log in' })).toHaveAttribute('href', href);
  });

  it('has a skip link that moves focus to the page content', async () => {
    const user = userEvent.setup();
    show('/explore');

    await user.tab();
    expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveFocus();
    await user.keyboard('{Enter}');

    expect(screen.getByRole('main')).toHaveFocus();
  });
});
