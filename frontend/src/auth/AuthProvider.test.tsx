import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../api/client';
import { AuthProvider } from './AuthProvider';
import { useAuth } from './useAuth';

vi.mock('../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

function Probe() {
  const auth = useAuth();
  return (
    <>
      <output data-testid="auth">{`${auth.status} ${auth.username ?? '-'} ${auth.role ?? '-'}`}</output>
      <button
        type="button"
        onClick={() => {
          auth.signedIn('kitchen_ops', 'ADMIN');
        }}
      >
        Sign in as admin
      </button>
      <button
        type="button"
        onClick={() => {
          auth.signedOut();
        }}
      >
        Sign out
      </button>
    </>
  );
}

function sessionAnswers(body: unknown) {
  mockedGet.mockResolvedValue({ kind: 'response', ok: true, status: 200, body });
}

const show = () =>
  render(
    <AuthProvider>
      <Probe />
    </AuthProvider>,
  );

describe('AuthProvider', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('reads the role from the session', async () => {
    sessionAnswers({ authenticated: true, account: { username: 'kitchen_ops', role: 'ADMIN' } });

    show();

    expect(await screen.findByText('signed-in kitchen_ops ADMIN')).toBeInTheDocument();
  });

  it('has no role when signed out', async () => {
    sessionAnswers({ authenticated: false });

    show();

    expect(await screen.findByText('signed-out - -')).toBeInTheDocument();
  });

  it('takes the role given at sign-in and forgets it at sign-out', async () => {
    const user = userEvent.setup();
    sessionAnswers({ authenticated: false });
    show();
    await screen.findByText('signed-out - -');

    await user.click(screen.getByRole('button', { name: 'Sign in as admin' }));
    expect(screen.getByTestId('auth')).toHaveTextContent('signed-in kitchen_ops ADMIN');

    await user.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(screen.getByTestId('auth')).toHaveTextContent('signed-out - -');
  });
});
