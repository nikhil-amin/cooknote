import { render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation } from 'react-router';
import { describe, expect, it, vi } from 'vitest';
import { App } from './App';
import { AuthContext } from './auth/authContext';
import { makeAuth } from './test/renderRoute';

// The redirects are what matters here, so no screen reaches the server.
vi.mock('./api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('./api/client')>();
  return { ...actual, getJson: vi.fn(() => Promise.resolve({ kind: 'unreachable' as const })) };
});

function Path() {
  return <output data-testid="path">{useLocation().pathname}</output>;
}

describe('App redirects from the addresses before the three-field entry form (V12)', () => {
  it.each([
    ['/submissions', '/'],
    ['/submissions/abc', '/in-review/abc'],
    ['/submissions/abc/review', '/in-review/abc'],
  ])('sends %s to %s', async (from, to) => {
    render(
      <AuthContext value={makeAuth()}>
        <MemoryRouter initialEntries={[from]}>
          <App />
          <Path />
        </MemoryRouter>
      </AuthContext>,
    );

    expect(await screen.findByTestId('path')).toHaveTextContent(new RegExp(`^${to}$`));
  });
});
