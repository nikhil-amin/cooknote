import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson, putJson, type ApiResult } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { AccountSettingsPage } from './AccountSettingsPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPut = vi.mocked(putJson);
const mockedDelete = vi.mocked(deleteJson);

function problem(status: number, code: string, detail: string): ApiResult<never> {
  return {
    kind: 'response',
    ok: false,
    status,
    body: { type: 'about:blank', title: 'Problem', status, detail, instance: '/x', code },
  };
}

function liveRegion(): HTMLElement {
  const region = document.querySelector<HTMLElement>('[aria-live="polite"]');
  if (region === null) {
    throw new Error('no polite live region');
  }
  return region;
}

describe('AccountSettingsPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPut.mockReset();
    mockedDelete.mockReset();
  });

  it('logs out and goes to login', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const auth = makeAuth();
    renderRoute(<AccountSettingsPage />, { path: '/account', auth });

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/session');
    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/login$/);
    expect(auth.signedOut).toHaveBeenCalledWith('logout');
  });

  it('stays signed in and explains when logout cannot reach the server', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const auth = makeAuth();
    renderRoute(<AccountSettingsPage />, { path: '/account', auth });

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByText(/can’t reach its server/i)).toBeVisible();
    expect(auth.signedOut).not.toHaveBeenCalled();
  });

  it('cannot be asked to log out twice', async () => {
    const user = userEvent.setup();
    mockedDelete.mockReturnValue(new Promise(() => undefined));
    renderRoute(<AccountSettingsPage />, { path: '/account' });

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(screen.getByRole('button', { name: 'Logging out…' })).toBeDisabled();
  });

  it('shows the current username and links to the other account screens', () => {
    renderRoute(<AccountSettingsPage />, { path: '/account' });

    expect(screen.getByRole('heading', { level: 1, name: 'Account settings' })).toBeInTheDocument();
    expect(screen.getByText('Cook_Book')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Change password' })).toHaveAttribute(
      'href',
      '/account/password',
    );
    expect(screen.getByRole('link', { name: 'Delete account' })).toHaveAttribute(
      'href',
      '/account/delete',
    );
    expect(screen.getByRole('link', { name: /back/i })).toHaveAttribute('href', '/');
  });

  it('announces an available name in the polite live region', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'New_Name', available: true },
    });
    renderRoute(<AccountSettingsPage />, { path: '/account' });
    expect(liveRegion()).toBeEmptyDOMElement();

    await user.type(screen.getByLabelText('New username'), 'New_Name');
    await user.click(screen.getByRole('button', { name: 'Check availability' }));

    await screen.findByText('New_Name is available.');
    expect(liveRegion()).toHaveTextContent('New_Name is available.');
    expect(mockedGet).toHaveBeenCalledWith(
      '/api/v1/account/username-availability?username=New_Name',
    );
  });

  it('announces an unavailable or invalid name', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce({
        kind: 'response',
        ok: true,
        status: 200,
        body: { username: 'admin', available: false, reason: 'UNAVAILABLE' },
      })
      .mockResolvedValueOnce({
        kind: 'response',
        ok: true,
        status: 200,
        body: { username: 'a b', available: false, reason: 'USERNAME_INVALID' },
      });
    renderRoute(<AccountSettingsPage />, { path: '/account' });
    const input = screen.getByLabelText('New username');

    await user.type(input, 'admin');
    await user.click(screen.getByRole('button', { name: 'Check availability' }));
    expect(await screen.findByText('admin is not available.')).toBeInTheDocument();
    expect(liveRegion()).toHaveTextContent('admin is not available.');

    await user.clear(input);
    await user.type(input, 'a b');
    await user.click(screen.getByRole('button', { name: 'Check availability' }));
    expect(
      await screen.findByText('a b is not valid. Use 3 to 30 letters, digits or underscores.'),
    ).toBeInTheDocument();
  });

  it('saves the new username and updates the signed-in name', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'New_Name' },
    });
    const auth = makeAuth();
    renderRoute(<AccountSettingsPage />, { path: '/account', auth });

    await user.type(screen.getByLabelText('New username'), 'New_Name');
    await user.click(screen.getByRole('button', { name: 'Save username' }));

    expect(await screen.findByText('Username changed to New_Name')).toBeVisible();
    expect(auth.signedIn).toHaveBeenCalledWith('New_Name', 'USER');
    expect(mockedPut).toHaveBeenCalledWith('/api/v1/account/username', { username: 'New_Name' });
  });

  it('shows USERNAME_UNAVAILABLE on the field', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue(
      problem(409, 'USERNAME_UNAVAILABLE', 'This username is not available.'),
    );
    renderRoute(<AccountSettingsPage />, { path: '/account' });

    await user.type(screen.getByLabelText('New username'), 'Taken_Name');
    await user.click(screen.getByRole('button', { name: 'Save username' }));

    expect(await screen.findByLabelText('New username')).toHaveAccessibleDescription(
      expect.stringContaining('This username is not available.') as string,
    );
  });

  it('explains ACCOUNT_CHANGED_CONCURRENTLY', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue(
      problem(409, 'ACCOUNT_CHANGED_CONCURRENTLY', 'Your account was changed elsewhere.'),
    );
    renderRoute(<AccountSettingsPage />, { path: '/account' });

    await user.type(screen.getByLabelText('New username'), 'New_Name');
    await user.click(screen.getByRole('button', { name: 'Save username' }));

    expect(
      await screen.findByText('Your account was changed elsewhere. Please try again.'),
    ).toBeVisible();
  });
});
