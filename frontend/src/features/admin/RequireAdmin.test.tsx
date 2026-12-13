import { act, render, screen } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { AuthProvider } from '../../auth/AuthProvider';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { RequireAdmin } from './RequireAdmin';

const guarded = <RequireAdmin>Admin figures</RequireAdmin>;
const admin = makeAuth({ username: 'kitchen_ops', role: 'ADMIN' });

function Where() {
  const location = useLocation();
  return <output data-testid="location">{location.pathname + location.search}</output>;
}

describe('RequireAdmin', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('waits while the session is checked', () => {
    renderRoute(guarded, {
      path: '/admin',
      auth: makeAuth({ status: 'loading', username: null, role: null }),
    });

    expect(screen.getByRole('status')).toHaveTextContent('Loading…');
    expect(screen.queryByText('Admin figures')).not.toBeInTheDocument();
  });

  it('sends a visitor to Login and keeps the address with its query', () => {
    renderRoute(guarded, {
      path: '/admin/submissions',
      url: '/admin/submissions?status=FAILED',
      auth: makeAuth({ status: 'signed-out', username: null, role: null }),
    });

    expect(screen.getByTestId('location')).toHaveTextContent(
      '/login?returnTo=%2Fadmin%2Fsubmissions%3Fstatus%3DFAILED',
    );
  });

  it('tells a user they have no access and shows nothing of the admin area', () => {
    const fetch = vi.fn();
    vi.stubGlobal('fetch', fetch);

    renderRoute(guarded, { path: '/admin' });

    expect(
      screen.getByRole('heading', { name: 'You don’t have access to this page' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to My Recipes' })).toHaveAttribute('href', '/');
    expect(screen.getByRole('navigation', { name: 'Main' })).toBeInTheDocument();
    expect(screen.queryByText('Admin figures')).not.toBeInTheDocument();
    expect(fetch).not.toHaveBeenCalled();
  });

  it('shows the page to an administrator', () => {
    renderRoute(guarded, { path: '/admin', auth: admin });

    expect(screen.getByText('Admin figures')).toBeInTheDocument();
  });

  it('sends an administrator whose session ends to Login with the address', async () => {
    const answer = (status: number, body: unknown, type = 'application/json') =>
      new Response(JSON.stringify(body), { status, headers: { 'Content-Type': type } });
    const fetch = vi
      .fn()
      .mockResolvedValueOnce(
        answer(200, {
          authenticated: true,
          account: { username: 'kitchen_ops', role: 'ADMIN' },
        }),
      )
      .mockResolvedValueOnce(
        answer(
          401,
          { type: 'about:blank', title: 'Unauthorized', status: 401, code: 'NOT_AUTHENTICATED' },
          'application/problem+json',
        ),
      );
    vi.stubGlobal('fetch', fetch);
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/admin']}>
          <Routes>
            <Route path="/admin" element={guarded} />
            <Route path="/login" element={<Where />} />
          </Routes>
        </MemoryRouter>
      </AuthProvider>,
    );
    await screen.findByText('Admin figures');

    await act(async () => {
      await getJson('/api/v1/admin/dashboard');
    });

    expect(screen.getByTestId('location')).toHaveTextContent('/login?ended=1&returnTo=%2Fadmin');
  });
});
