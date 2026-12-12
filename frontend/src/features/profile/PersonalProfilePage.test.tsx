import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson } from '../../api/client';
import { AuthContext } from '../../auth/authContext';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { card } from '../explore/testData';
import { okResult } from '../submissions/testData';
import { PersonalProfilePage } from './PersonalProfilePage';
import { profileRecipes, profileSummary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedDelete = vi.mocked(deleteJson);

function answer(items = [card()]) {
  mockedGet.mockImplementation((path) => {
    const username = path.split('/')[5] ?? '';
    return Promise.resolve(
      path.endsWith('/recipes')
        ? (okResult(profileRecipes(items)) as never)
        : (okResult(profileSummary({ username, publishedRecipeCount: items.length })) as never),
    );
  });
}

const show = (auth = makeAuth()) => {
  renderRoute(<PersonalProfilePage />, { path: '/profile', auth });
};

const heading = (name: string) => screen.findByRole('heading', { level: 1, name });

describe('PersonalProfilePage', () => {
  beforeEach(() => {
    answer();
  });

  afterEach(() => {
    vi.resetAllMocks();
  });

  it('shows the signed-in user’s public profile with the way to the account', async () => {
    show();

    expect(await heading('Cook_Book')).toBeVisible();
    expect(document.title).toBe('Your profile · CookNote');
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/Cook_Book');
    expect(screen.getByRole('link', { name: 'Account settings' })).toHaveAttribute(
      'href',
      '/account',
    );
  });

  it('has its own words for an empty profile', async () => {
    answer([]);
    show();

    expect(await screen.findByText('You haven’t published any recipes yet.')).toBeVisible();
  });

  it('logs out and goes to login', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const auth = makeAuth();
    show(auth);
    await heading('Cook_Book');

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/session');
    expect(await screen.findByTestId('location')).toHaveTextContent(/^\/login$/);
    expect(auth.signedOut).toHaveBeenCalledWith('logout');
  });

  it('explains when logout fails', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    show();
    await heading('Cook_Book');

    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByText(/can’t reach its server/i)).toBeVisible();
  });

  it('keeps Account settings and Log out when the profile cannot be loaded', async () => {
    mockedGet.mockResolvedValue({ kind: 'unreachable' });
    show();

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'Account settings' })).toBeVisible();
    expect(screen.getByRole('button', { name: 'Log out' })).toBeVisible();
  });

  it('loads the new name after the username changes', async () => {
    const view = (username: string) => (
      <AuthContext value={makeAuth({ username })}>
        <MemoryRouter>
          <PersonalProfilePage />
        </MemoryRouter>
      </AuthContext>
    );
    const { rerender } = render(view('Cook_Book'));
    await heading('Cook_Book');

    rerender(view('New_Name'));

    expect(await heading('New_Name')).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/New_Name');
  });
});
