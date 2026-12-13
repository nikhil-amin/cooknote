import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson } from '../../api/client';
import { AuthContext } from '../../auth/authContext';
import { makeAuth } from '../../test/renderRoute';
import { AdminLayout } from './AdminLayout';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn() };
});

const mockedDelete = vi.mocked(deleteJson);

function show(url: string, auth = makeAuth({ username: 'kitchen_ops', role: 'ADMIN' })) {
  render(
    <AuthContext value={auth}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route element={<AdminLayout />}>
            <Route path="*" element={<main>Admin page</main>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  );
  return auth;
}

const nav = () => screen.getByRole('navigation', { name: 'Admin' });

describe('AdminLayout', () => {
  afterEach(() => {
    mockedDelete.mockReset();
  });

  it('frames the page with a skip link, the admin heading and the username', () => {
    show('/admin');

    expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveAttribute('href', '#main');
    const header = screen.getByRole('banner');
    expect(header).toHaveTextContent('CookNote admin');
    expect(header).toHaveTextContent('kitchen_ops');
    expect(screen.getByText('Admin page')).toBeInTheDocument();
  });

  it('offers the admin screens and Log out', () => {
    show('/admin');

    expect(
      within(nav())
        .getAllByRole('link')
        .map((link) => [link.textContent, link.getAttribute('href')]),
    ).toEqual([
      ['Dashboard', '/admin'],
      ['AI analysis', '/admin/submissions?status=FAILED'],
      ['Change password', '/admin/password'],
    ]);
    expect(within(nav()).getByRole('button', { name: 'Log out' })).toBeInTheDocument();
  });

  it.each([
    ['/admin', 'Dashboard'],
    ['/admin/submissions?status=PROCESSING', 'AI analysis'],
    ['/admin/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c', 'AI analysis'],
    ['/admin/password', 'Change password'],
  ])('marks the current screen at %s', (url, name) => {
    show(url);

    const current = within(nav())
      .getAllByRole('link')
      .filter((link) => link.getAttribute('aria-current') === 'page');
    expect(current.map((link) => link.textContent)).toEqual([name]);
  });

  it('logs out', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const auth = show('/admin');

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/session');
    expect(auth.signedOut).toHaveBeenCalledWith('logout');
  });
});
