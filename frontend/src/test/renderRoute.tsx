import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { vi } from 'vitest';
import { AuthContext, type AuthContextValue } from '../auth/authContext';

/** An auth context value with spy callbacks; signed in as Cook_Book unless overridden. */
export function makeAuth(overrides: Partial<AuthContextValue> = {}): AuthContextValue {
  const signedIn = (overrides.status ?? 'signed-in') === 'signed-in';
  return {
    status: 'signed-in',
    username: 'Cook_Book',
    role: signedIn ? 'USER' : null,
    reason: null,
    signedIn: vi.fn(),
    signedOut: vi.fn(),
    ...overrides,
  };
}

/** Shows where the router went, for asserting redirects and navigation. */
function LocationDisplay() {
  const location = useLocation();
  return (
    <output data-testid="location" data-state={JSON.stringify(location.state ?? null)}>
      {location.pathname + location.search}
    </output>
  );
}

/**
 * Renders `element` at `path`, starting from `url`. Any navigation away lands on a catch-all
 * route that shows the new location in `data-testid="location"`.
 */
export function renderRoute(
  element: ReactElement,
  {
    path,
    url = path,
    auth = makeAuth(),
    state,
  }: { path: string; url?: string; auth?: AuthContextValue; state?: unknown },
) {
  return render(
    <AuthContext value={auth}>
      <MemoryRouter initialEntries={[state === undefined ? url : { pathname: url, state }]}>
        <Routes>
          <Route path={path} element={element} />
          <Route path="*" element={<LocationDisplay />} />
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  );
}
