import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { LandingPage } from './LandingPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn() };
});

const mockedDelete = vi.mocked(deleteJson);

describe('LandingPage', () => {
  afterEach(() => {
    mockedDelete.mockReset();
  });

  it('offers Add Recipe as the primary action and links to pending AI submissions', () => {
    renderRoute(<LandingPage />, { path: '/' });

    const add = screen.getByRole('link', { name: 'Add Recipe' });
    expect(add).toHaveAttribute('href', '/recipes/new');
    expect(add).toHaveClass('button--primary');
    expect(screen.getByRole('link', { name: 'Pending AI submissions' })).toHaveAttribute(
      'href',
      '/submissions',
    );
  });

  it('greets the signed-in user and links to account settings', () => {
    renderRoute(<LandingPage />, { path: '/' });

    expect(screen.getByText(/signed in as/i)).toHaveTextContent('Signed in as Cook_Book');
    expect(screen.getByRole('link', { name: 'Account settings' })).toHaveAttribute(
      'href',
      '/account',
    );
  });

  it('logs out and goes to login', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const auth = makeAuth();
    renderRoute(<LandingPage />, { path: '/', auth });

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/session');
    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/login$/);
    expect(auth.signedOut).toHaveBeenCalledWith('logout');
  });

  it('stays signed in and explains when logout cannot reach the server', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const auth = makeAuth();
    renderRoute(<LandingPage />, { path: '/', auth });

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByText(/can’t reach its server/i)).toBeVisible();
    expect(auth.signedOut).not.toHaveBeenCalled();
  });
});
