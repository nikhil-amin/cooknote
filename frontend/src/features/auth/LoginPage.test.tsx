import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { postJson, type ApiResult } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { LoginPage } from './LoginPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, postJson: vi.fn() };
});

const mockedPost = vi.mocked(postJson);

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
      detail: 'The username or password is incorrect.',
      instance: '/api/v1/session',
      code,
      ...extra,
    },
  };
}

function renderLogin(url = '/login', overrides = {}) {
  const auth = makeAuth({ status: 'signed-out', username: null, ...overrides });
  renderRoute(<LoginPage />, { path: '/login', url, auth });
  return auth;
}

async function logIn(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText('Username'), 'cook_book');
  await user.type(screen.getByLabelText('Password'), 'simmering-tomatoes');
  await user.click(screen.getByRole('button', { name: 'Log in' }));
}

describe('LoginPage', () => {
  afterEach(() => {
    mockedPost.mockReset();
  });

  it('lets a visitor browse public recipes without logging in', () => {
    renderLogin();

    expect(screen.getByRole('link', { name: 'Browse public recipes' })).toHaveAttribute(
      'href',
      '/explore',
    );
  });

  it('logs in and goes to the landing page', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'Cook_Book' },
    });
    const auth = renderLogin();

    await logIn(user);

    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/$/);
    expect(auth.signedIn).toHaveBeenCalledWith('Cook_Book', 'USER');
    expect(mockedPost).toHaveBeenCalledWith('/api/v1/session', {
      username: 'cook_book',
      password: 'simmering-tomatoes',
    });
  });

  it.each([
    ['/login', '/admin'],
    ['/login?returnTo=%2Faccount', '/admin'],
    ['/login?returnTo=%2Fadmin%2Fpassword', '/admin/password'],
  ])('takes an administrator from %s to %s', async (url, destination) => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'kitchen_ops', role: 'ADMIN' },
    });
    const auth = renderLogin(url);

    await logIn(user);

    expect((await screen.findByTestId('location')).textContent).toBe(destination);
    expect(auth.signedIn).toHaveBeenCalledWith('kitchen_ops', 'ADMIN');
  });

  it('takes a user with an admin returnTo there, where they are told they have no access', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'Cook_Book', role: 'USER' },
    });
    renderLogin('/login?returnTo=%2Fadmin');

    await logIn(user);

    expect((await screen.findByTestId('location')).textContent).toBe('/admin');
  });

  it('returns to an allowed returnTo path', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'Cook_Book' },
    });
    renderLogin('/login?returnTo=%2Faccount');

    await logIn(user);

    expect(await screen.findByTestId('location')).toHaveTextContent('/account');
  });

  it('ignores a returnTo that leaves the app', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue({
      kind: 'response',
      ok: true,
      status: 200,
      body: { username: 'Cook_Book' },
    });
    renderLogin('/login?returnTo=%2F%2Fevil.com');

    await logIn(user);

    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/$/);
  });

  it('shows a form message and clears the password on INVALID_CREDENTIALS', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(problem(401, 'INVALID_CREDENTIALS'));
    renderLogin();

    await logIn(user);

    expect(await screen.findByText('The username or password is incorrect.')).toBeVisible();
    expect(screen.getByLabelText('Username')).toHaveValue('cook_book');
    expect(screen.getByLabelText('Password')).toHaveValue('');
  });

  it('states the wait in minutes on LOGIN_THROTTLED', async () => {
    const user = userEvent.setup();
    mockedPost.mockResolvedValue(
      problem(429, 'LOGIN_THROTTLED', { retryAfterSeconds: 840, detail: 'Too many attempts.' }),
    );
    renderLogin();

    await logIn(user);

    expect(await screen.findByText('Too many attempts. Try again in 14 minutes.')).toBeVisible();
  });

  it('shows the session-ended notice from ?ended=1', () => {
    renderLogin('/login?ended=1&returnTo=%2Faccount');

    expect(screen.getByText('Your session has ended. Please log in again.')).toBeVisible();
  });

  it('shows the deletion notice after an account deletion', () => {
    renderLogin('/login', { reason: 'deleted' });

    expect(screen.getByText('Your account has been deleted.')).toBeVisible();
  });

  it('links to registration', () => {
    renderLogin();

    expect(screen.getByRole('heading', { level: 1, name: 'Log in' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /create an account/i })).toHaveAttribute(
      'href',
      '/register',
    );
  });
});
