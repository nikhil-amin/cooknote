import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { postJson, type ApiResult } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { DeleteAccountPage } from './DeleteAccountPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, postJson: vi.fn() };
});

const mockedPost = vi.mocked(postJson);

const WARNING = 'Deleting your account is permanent and cannot be undone.';

function wrongPassword(): ApiResult<never> {
  return {
    kind: 'response',
    ok: false,
    status: 400,
    body: {
      type: 'about:blank',
      title: 'Problem',
      status: 400,
      detail: 'The password you entered is incorrect.',
      instance: '/api/v1/account/deletion',
      code: 'CURRENT_PASSWORD_INCORRECT',
    },
  };
}

describe('DeleteAccountPage', () => {
  afterEach(() => {
    mockedPost.mockReset();
  });

  it('shows the warning before the password field (FR-016)', () => {
    renderRoute(<DeleteAccountPage />, { path: '/account/delete' });

    const warning = screen.getByText(WARNING);
    const password = screen.getByLabelText('Password');
    expect(warning.compareDocumentPosition(password) & Node.DOCUMENT_POSITION_FOLLOWING).toBe(
      Node.DOCUMENT_POSITION_FOLLOWING,
    );
    expect(password).toHaveAttribute('type', 'password');
  });

  it('labels the destructive button with text and an icon, not colour alone', () => {
    renderRoute(<DeleteAccountPage />, { path: '/account/delete' });

    const button = screen.getByRole('button', { name: 'Delete my account' });
    expect(button).toHaveClass('button--danger');
    expect(button.querySelector('[aria-hidden="true"]')).not.toBeNull();
  });

  it('shows a message on a wrong password and keeps the user signed in', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(wrongPassword());
    const auth = makeAuth();
    renderRoute(<DeleteAccountPage />, { path: '/account/delete', auth });

    await user.type(screen.getByLabelText('Password'), 'not-the-password');
    await user.click(screen.getByRole('button', { name: 'Delete my account' }));

    expect(await screen.findByLabelText('Password')).toHaveAccessibleDescription(
      expect.stringContaining('The password you entered is incorrect.') as string,
    );
    expect(auth.signedOut).not.toHaveBeenCalled();
  });

  it('signs out with the deletion reason and goes to /login', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const auth = makeAuth();
    renderRoute(<DeleteAccountPage />, { path: '/account/delete', auth });

    await user.type(screen.getByLabelText('Password'), 'simmering-tomatoes-42');
    await user.click(screen.getByRole('button', { name: 'Delete my account' }));

    expect(await screen.findByTestId('location')).toHaveTextContent('/login');
    expect(auth.signedOut).toHaveBeenCalledWith('deleted');
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/account/deletion', {
      password: 'simmering-tomatoes-42',
    });
  });

  it('cancel goes back to account settings', () => {
    renderRoute(<DeleteAccountPage />, { path: '/account/delete' });

    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute('href', '/account');
  });
});
