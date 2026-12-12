import { screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { card } from '../explore/testData';
import { okResult } from '../submissions/testData';
import { PublicProfilePage } from './PublicProfilePage';
import { profileRecipes, profileSummary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

function show(username: string) {
  renderRoute(<PublicProfilePage />, { path: '/cooks/:username', url: `/cooks/${username}` });
}

describe('PublicProfilePage', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('shows the profile named in the address', async () => {
    mockedGet.mockImplementation((path) =>
      Promise.resolve(
        path.endsWith('/recipes')
          ? (okResult(profileRecipes([card()])) as never)
          : (okResult(profileSummary()) as never),
      ),
    );
    show('asha_cooks');

    expect(await screen.findByRole('heading', { level: 1, name: 'asha_cooks' })).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/asha_cooks');
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/profiles/asha_cooks/recipes');
    await waitFor(() => {
      expect(document.title).toBe('asha_cooks · CookNote');
    });
  });

  it.each(['ab', 'a-b', 'a.b', 'x'.repeat(31)])(
    'answers not found for %s without asking the server',
    (username) => {
      show(username);

      expect(screen.getByRole('heading', { level: 1, name: 'Profile not found' })).toBeVisible();
      expect(mockedGet).not.toHaveBeenCalled();
    },
  );
});
