import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { makeAuth, renderRoute } from '../test/renderRoute';
import { RequireAnonymous } from './RequireAnonymous';
import { RequireAuth } from './RequireAuth';

function show(url: string, auth = makeAuth()) {
  renderRoute(
    <RequireAnonymous>
      <p>Login form</p>
    </RequireAnonymous>,
    { path: '/login', url, auth },
  );
}

describe('RequireAnonymous', () => {
  it('shows its content to a visitor', () => {
    show('/login', makeAuth({ status: 'signed-out', username: null }));

    expect(screen.getByText('Login form')).toBeVisible();
  });

  it('sends a signed-in user home', () => {
    show('/login');

    expect(screen.getByTestId('location')).toHaveTextContent(/^\/$/);
  });

  // This redirect happens as soon as Login succeeds, so it must lead where Login would (FR-030).
  it('sends a user who has just logged in to where they came from', () => {
    show('/login?returnTo=%2Frecipes%2F6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c');

    expect(screen.getByTestId('location')).toHaveTextContent(
      '/recipes/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    );
  });

  it('never follows a return address outside the app', () => {
    show('/login?returnTo=https%3A%2F%2Fevil.example');

    expect(screen.getByTestId('location')).toHaveTextContent(/^\/$/);
  });
});

describe('guards for an administrator (009)', () => {
  const admin = makeAuth({ username: 'kitchen_ops', role: 'ADMIN' });

  it.each(['/', '/saved', '/account', '/recipes/new'])(
    'sends an administrator from %s to the admin area',
    (path) => {
      renderRoute(<RequireAuth>Secret recipes</RequireAuth>, { path, auth: admin });

      expect(screen.queryByText('Secret recipes')).not.toBeInTheDocument();
      expect(screen.getByTestId('location')).toHaveTextContent(/^\/admin$/);
    },
  );

  it('sends a signed-in administrator away from Login and Register', () => {
    renderRoute(<RequireAnonymous>Login form</RequireAnonymous>, {
      path: '/login',
      url: '/login?returnTo=%2Faccount',
      auth: admin,
    });

    expect(screen.getByTestId('location')).toHaveTextContent(/^\/admin$/);
  });
});
