import { render, screen, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { describe, expect, it } from 'vitest';
import { AuthContext, type AuthContextValue } from '../auth/authContext';
import { makeAuth } from '../test/renderRoute';
import { OpenLayout } from './OpenLayout';

function show(auth: AuthContextValue) {
  return render(
    <AuthContext value={auth}>
      <MemoryRouter initialEntries={['/explore']}>
        <Routes>
          <Route element={<OpenLayout />}>
            <Route path="/explore" element={<main>Page content</main>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  );
}

function Where() {
  const location = useLocation();
  return <output data-testid="location">{location.pathname + location.search}</output>;
}

const links = () =>
  within(screen.getByRole('navigation', { name: 'Main' }))
    .getAllByRole('link')
    .map((link) => link.textContent);

describe('OpenLayout', () => {
  it('waits while the session is checked', () => {
    show(makeAuth({ status: 'loading', username: null }));

    expect(screen.getByRole('status')).toHaveTextContent('Loading…');
    expect(screen.queryByText('Page content')).not.toBeInTheDocument();
  });

  it('shows the main navigation to a signed-in user', () => {
    show(makeAuth());

    expect(screen.getByText('Page content')).toBeVisible();
    expect(links()).toEqual([
      expect.stringContaining('My Recipes'),
      expect.stringContaining('Explore'),
      expect.stringContaining('Saved'),
      expect.stringContaining('Add Recipe'),
      expect.stringContaining('Profile'),
    ]);
  });

  it('sends a user whose session ends on the screen to Login, as elsewhere', () => {
    const view = (auth: AuthContextValue) => (
      <AuthContext value={auth}>
        <MemoryRouter initialEntries={['/explore?q=dal']}>
          <Routes>
            <Route element={<OpenLayout />}>
              <Route path="/explore" element={<main>Page content</main>} />
            </Route>
            <Route path="/login" element={<Where />} />
          </Routes>
        </MemoryRouter>
      </AuthContext>
    );
    const { rerender } = render(view(makeAuth()));

    rerender(view(makeAuth({ status: 'signed-out', username: null, reason: 'ended' })));

    expect(screen.getByTestId('location')).toHaveTextContent(
      '/login?ended=1&returnTo=%2Fexplore%3Fq%3Ddal',
    );
  });

  it('shows the visitor header when signed out', () => {
    show(makeAuth({ status: 'signed-out', username: null }));

    expect(screen.getByText('Page content')).toBeVisible();
    expect(links()).toEqual(['Explore', 'Log in', 'Register']);
  });
});

describe('OpenLayout for an administrator (009)', () => {
  it('shows the public frame with the admin area and Log out', () => {
    show(makeAuth({ username: 'kitchen_ops', role: 'ADMIN' }));

    expect(screen.getByText('Page content')).toBeVisible();
    expect(links()).toEqual(['Explore', 'Admin area']);
    expect(screen.getByRole('link', { name: 'Admin area' })).toHaveAttribute('href', '/admin');
    expect(screen.getByRole('button', { name: 'Log out' })).toBeInTheDocument();
  });
});
