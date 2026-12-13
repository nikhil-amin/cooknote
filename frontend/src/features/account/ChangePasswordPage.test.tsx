import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { putJson, type ApiResult } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { ChangePasswordPage } from './ChangePasswordPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, putJson: vi.fn() };
});

const mockedPut = vi.mocked(putJson);

function problem(
  status: number,
  code: string,
  extra: Record<string, unknown> = {},
): ApiResult<never> {
  return {
    kind: 'response',
    ok: false,
    status,
    body: {
      type: 'about:blank',
      title: 'Problem',
      status,
      detail: 'The password you entered is incorrect.',
      instance: '/api/v1/account/password',
      code,
      ...extra,
    },
  };
}

async function fillAndSubmit(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Current password'), 'simmering-tomatoes');
  await user.type(screen.getByLabelText('New password'), 'roasted-peppers');
  await user.type(screen.getByLabelText('Confirm new password'), 'roasted-peppers');
  await user.click(screen.getByRole('button', { name: 'Change password' }));
}

describe('ChangePasswordPage', () => {
  afterEach(() => {
    mockedPut.mockReset();
  });

  it('has three password fields with show/hide', () => {
    renderRoute(<ChangePasswordPage />, { path: '/account/password' });

    expect(screen.getByRole('heading', { level: 1, name: 'Change password' })).toBeInTheDocument();
    for (const label of ['Current password', 'New password', 'Confirm new password']) {
      expect(screen.getByLabelText(label)).toHaveAttribute('type', 'password');
    }
    expect(screen.getAllByRole('button', { name: 'Show password' })).toHaveLength(3);
  });

  it('shows CURRENT_PASSWORD_INCORRECT on the current-password field', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue(problem(400, 'CURRENT_PASSWORD_INCORRECT'));
    renderRoute(<ChangePasswordPage />, { path: '/account/password' });

    await fillAndSubmit(user);

    expect(await screen.findByLabelText('Current password')).toHaveAccessibleDescription(
      'The password you entered is incorrect.',
    );
    expect(screen.getByLabelText('Current password')).toHaveAttribute('aria-invalid', 'true');
  });

  it('shows new-password rule errors on their fields', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [
          {
            field: 'newPassword',
            code: 'PASSWORD_UNCHANGED',
            message: 'Choose a password different from your current one.',
          },
        ],
      }),
    );
    renderRoute(<ChangePasswordPage />, { path: '/account/password' });

    await fillAndSubmit(user);

    expect(await screen.findByLabelText('New password')).toHaveAccessibleDescription(
      expect.stringContaining('Choose a password different from your current one.') as string,
    );
  });

  it('confirms success and clears the fields', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    renderRoute(<ChangePasswordPage />, { path: '/account/password' });

    await fillAndSubmit(user);

    expect(
      await screen.findByText('Password changed. Other devices have been signed out.'),
    ).toBeVisible();
    expect(mockedPut).toHaveBeenCalledWith('/api/v1/account/password', {
      currentPassword: 'simmering-tomatoes',
      newPassword: 'roasted-peppers',
      newPasswordConfirmation: 'roasted-peppers',
    });
    expect(screen.getByLabelText('Current password')).toHaveValue('');
    expect(screen.getByLabelText('New password')).toHaveValue('');
  });

  it('cancel goes back to account settings', async () => {
    const user = userEvent.setup();
    renderRoute(<ChangePasswordPage />, { path: '/account/password' });

    await user.click(screen.getByRole('link', { name: 'Cancel' }));

    expect(screen.getByTestId('location')).toHaveTextContent('/account');
  });
});

describe('ChangePasswordPage in the admin area (009)', () => {
  afterEach(() => {
    mockedPut.mockReset();
  });

  it('cancels to the admin dashboard', () => {
    renderRoute(<ChangePasswordPage returnTo="/admin" />, { path: '/admin/password' });

    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute('href', '/admin');
  });

  it('goes to the admin dashboard after the change, saying so there', async () => {
    const user = userEvent.setup();
    mockedPut.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    renderRoute(<ChangePasswordPage returnTo="/admin" />, { path: '/admin/password' });

    await fillAndSubmit(user);

    const location = await screen.findByTestId('location');
    expect(location.textContent).toBe('/admin');
    expect(location.getAttribute('data-state')).toContain('Password changed');
  });
});
