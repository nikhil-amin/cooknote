import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson, type ApiResult } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { RegistrationPage } from './RegistrationPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn() };
});

const mockedPost = vi.mocked(postJson);
const mockedGet = vi.mocked(getJson);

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
      detail: 'This username is not available.',
      instance: '/api/v1/accounts',
      code,
      ...extra,
    },
  };
}

function renderPage() {
  const auth = makeAuth({ status: 'signed-out', username: null });
  renderRoute(<RegistrationPage />, { path: '/register', auth });
  return auth;
}

async function fillAndSubmit(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Username'), 'Cook_Book');
  await user.type(screen.getByLabelText('Password'), 'simmering-tomatoes');
  await user.type(screen.getByLabelText('Confirm password'), 'simmering-tomatoes');
  await user.click(screen.getByRole('button', { name: 'Create account' }));
}

describe('RegistrationPage', () => {
  afterEach(() => {
    mockedPost.mockReset();
    mockedGet.mockReset();
  });

  it('lets a visitor browse public recipes without registering', () => {
    renderRoute(<RegistrationPage />, {
      path: '/register',
      auth: makeAuth({ status: 'signed-out', username: null }),
    });

    expect(screen.getByRole('link', { name: 'Browse public recipes' })).toHaveAttribute(
      'href',
      '/explore',
    );
  });

  it('shows the no-recovery notice above the fields', () => {
    renderPage();

    const notice = screen.getByText(
      'CookNote has no password recovery. If you forget your password, your account cannot be recovered.',
    );
    const username = screen.getByLabelText('Username');
    expect(
      notice.compareDocumentPosition(username) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(screen.getByRole('heading', { level: 1, name: 'Create account' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /log in/i })).toHaveAttribute('href', '/login');
  });

  it('offers show/hide on every password field', () => {
    renderPage();

    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password');
    expect(screen.getByLabelText('Confirm password')).toHaveAttribute('type', 'password');
    expect(screen.getAllByRole('button', { name: 'Show password' })).toHaveLength(2);
  });

  it('shows VALIDATION_FAILED errors on their fields and focuses the summary', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        detail: 'Some fields need attention.',
        errors: [
          {
            field: 'password',
            code: 'PASSWORD_TOO_COMMON',
            message: 'This password is too common.',
          },
          {
            field: 'passwordConfirmation',
            code: 'PASSWORD_CONFIRMATION_MISMATCH',
            message: 'The passwords do not match.',
          },
        ],
      }),
    );
    renderPage();

    await fillAndSubmit(user);

    expect(await screen.findByLabelText('Password')).toHaveAccessibleDescription(
      expect.stringContaining('This password is too common.') as string,
    );
    expect(screen.getByLabelText('Confirm password')).toHaveAttribute('aria-invalid', 'true');
    const summary = screen.getByRole('heading', {
      name: 'Please check the following',
    }).parentElement;
    expect(summary).toHaveFocus();
    expect(screen.getByRole('link', { name: 'This password is too common.' })).toHaveAttribute(
      'href',
      '#password',
    );
  });

  it('shows USERNAME_UNAVAILABLE on the username field', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(problem(409, 'USERNAME_UNAVAILABLE', { field: 'username' }));
    renderPage();

    await fillAndSubmit(user);

    expect(await screen.findByLabelText('Username')).toHaveAccessibleDescription(
      expect.stringContaining('This username is not available.') as string,
    );
  });

  it('signs in and goes to the landing page on success', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 201,
      body: { username: 'Cook_Book' },
    });
    const auth = renderPage();

    await fillAndSubmit(user);

    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/$/);
    expect(auth.signedIn).toHaveBeenCalledWith('Cook_Book', 'USER');
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/accounts', {
      username: 'Cook_Book',
      password: 'simmering-tomatoes',
      passwordConfirmation: 'simmering-tomatoes',
    });
  });

  it('disables submit while the request is in progress', async () => {
    const user = userEvent.setup();
    mockedPost.mockReturnValue(new Promise(() => undefined));
    renderPage();

    await fillAndSubmit(user);

    const button = screen.getByRole('button', { name: 'Creating account…' });
    expect(button).toBeDisabled();
  });

  it('keeps the inputs and clears the passwords after a network failure', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({ kind: 'unreachable' });
    renderPage();

    await fillAndSubmit(user);

    expect(await screen.findByText(/can’t reach its server/i)).toBeInTheDocument();
    expect(screen.getByLabelText('Username')).toHaveValue('Cook_Book');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(screen.getByLabelText('Confirm password')).toHaveValue('');
  });
});
