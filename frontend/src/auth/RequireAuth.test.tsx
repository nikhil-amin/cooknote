import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { makeAuth, renderRoute } from '../test/renderRoute';
import { RequireAnonymous } from './RequireAnonymous';
import { RequireAuth } from './RequireAuth';

describe('RequireAuth', () => {
  it('shows protected content when signed in', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, { path: '/account' });

    expect(screen.getByText('Secret recipes')).toBeInTheDocument();
  });

  it('sends an anonymous visitor to login with a return path', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, {
      path: '/account',
      auth: makeAuth({ status: 'signed-out', username: null }),
    });

    expect(screen.queryByText('Secret recipes')).not.toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent('/login?returnTo=%2Faccount');
  });

  it('adds the session-ended notice when the session expired', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, {
      path: '/account/password',
      auth: makeAuth({ status: 'signed-out', username: null, reason: 'ended' }),
    });

    expect(screen.getByTestId('location')).toHaveTextContent(
      '/login?ended=1&returnTo=%2Faccount%2Fpassword',
    );
  });

  it('sends a visitor at the home address to Explore', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, {
      path: '/',
      auth: makeAuth({ status: 'signed-out', username: null }),
    });

    expect(screen.getByTestId('location')).toHaveTextContent(/^\/explore$/);
  });

  it('still sends an ended session at the home address to Login', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, {
      path: '/',
      auth: makeAuth({ status: 'signed-out', username: null, reason: 'ended' }),
    });

    expect(screen.getByTestId('location')).toHaveTextContent('/login?ended=1&returnTo=%2F');
  });

  it('shows nothing protected while the session is loading', () => {
    renderRoute(<RequireAuth>Secret recipes</RequireAuth>, {
      path: '/account',
      auth: makeAuth({ status: 'loading', username: null }),
    });

    expect(screen.queryByText('Secret recipes')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Loading');
  });
});

describe('RequireAnonymous', () => {
  it('sends a signed-in user away from login', () => {
    renderRoute(<RequireAnonymous>Login form</RequireAnonymous>, { path: '/login' });

    expect(screen.queryByText('Login form')).not.toBeInTheDocument();
    expect(screen.getByTestId('location')).toHaveTextContent(/^\/$/);
  });

  it('shows the screen to an anonymous visitor', () => {
    renderRoute(<RequireAnonymous>Login form</RequireAnonymous>, {
      path: '/login',
      auth: makeAuth({ status: 'signed-out', username: null }),
    });

    expect(screen.getByText('Login form')).toBeInTheDocument();
  });
});
