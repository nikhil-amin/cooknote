import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { deleteJson, getJson } from '../../api/client';
import { mockViewport, scrollIntoView } from '../../test/browserMocks';
import { renderRoute } from '../../test/renderRoute';
import { card } from '../explore/testData';
import { okResult } from '../submissions/testData';
import { SavedPage } from './SavedPage';
import { savedPage } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), deleteJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedDelete = vi.mocked(deleteJson);
const NO_CONTENT = { kind: 'response', ok: true, status: 204, body: null } as const;
const END = 'That’s all your saved recipes.';

const PANEER = card({ id: 'a', name: 'Paneer Butter Masala' });
const CHICKEN = card({
  id: 'b',
  name: 'Butter Chicken',
  classification: 'NON_VEG',
  totalMinutes: null,
  creatorUsername: 'ravi',
});
const DAL = card({ id: 'c', name: 'Dal Tadka' });

function show() {
  renderRoute(<SavedPage />, { path: '/saved' });
}

// The recipe names: each card also links to its creator.
const names = () => screen.queryAllByRole('heading', { level: 2 }).map((h) => h.textContent);
const remove = (name: string) => screen.getByRole('button', { name: `Remove from Saved: ${name}` });
const loadMore = () => screen.getByRole('button', { name: 'Load more' });
const announcement = () => screen.getByTestId('saved-announcement');
const emptyHeading = () => screen.findByRole('heading', { level: 2, name: 'No saved recipes yet' });

describe('SavedPage', () => {
  beforeEach(() => {
    mockViewport({ narrow: false });
  });

  afterEach(() => {
    vi.resetAllMocks();
    vi.unstubAllGlobals();
  });

  it('is headed Saved recipes and shows loading first', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER])));
    show();

    expect(screen.getByRole('heading', { level: 1, name: 'Saved recipes' })).toBeInTheDocument();
    expect(document.title).toBe('Saved recipes · CookNote');
    expect(screen.getByText('Loading…')).toHaveAttribute('role', 'status');
    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/bookmarks');
  });

  it('shows each saved recipe, in the order the server gives them', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(within(first).getByRole('link', { name: PANEER.name })).toHaveAttribute(
      'href',
      '/recipes/a',
    );
    expect(within(second).getByRole('link', { name: 'ravi, view profile' })).toHaveAttribute(
      'href',
      '/cooks/ravi',
    );
    expect(first).toHaveTextContent('by asha_cooks');
    expect(second).toHaveTextContent('Non-veg');
    expect(second).toHaveTextContent('Total time not specified');
    expect(screen.getByText(END)).toBeVisible();
    expect(screen.queryByRole('searchbox')).not.toBeInTheDocument();
  });

  it('explains how to save when nothing is saved', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([])));
    show();

    expect(await emptyHeading()).toBeVisible();
    expect(
      screen.getByText('Open a recipe in Explore and choose Save to keep it here.'),
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'Browse Explore' })).toHaveAttribute(
      'href',
      '/explore',
    );
  });

  it('offers Try again when the first page fails', async () => {
    mockedGet
      .mockResolvedValueOnce({ kind: 'unreachable' })
      .mockResolvedValueOnce(okResult(savedPage([PANEER])));
    const user = userEvent.setup();
    show();

    await user.click(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
  });

  it('adds the next page with Load more, then moves focus to the end', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(savedPage([PANEER], 'two')))
      .mockResolvedValueOnce(okResult(savedPage([CHICKEN, DAL])));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });
    expect(screen.queryByText(END)).not.toBeInTheDocument();

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: DAL.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/bookmarks?cursor=two');
    expect(announcement()).toHaveTextContent(`2 more recipes loaded. ${END}`);
    expect(screen.getByTestId('saved-end')).toHaveFocus();
  });

  it('loads the next page by scrolling on a phone-width screen', async () => {
    mockViewport({ narrow: true });
    mockedGet
      .mockResolvedValueOnce(okResult(savedPage([PANEER], 'two')))
      .mockResolvedValueOnce(okResult(savedPage([CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    scrollIntoView();

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
    expect(announcement()).toHaveTextContent('1 more recipe loaded');
  });

  it('keeps what is shown when the next page fails', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(savedPage([PANEER], 'two')))
      .mockResolvedValue({ kind: 'unreachable' });
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(loadMore());

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    expect(screen.getByRole('link', { name: PANEER.name })).toBeVisible();
    expect(loadMore()).toBeVisible();
  });

  it('removes a card at once, announces it and focuses the next card', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER, CHICKEN, DAL])));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(CHICKEN.name));

    await waitFor(() => {
      expect(names()).toEqual([PANEER.name, DAL.name]);
    });
    expect(mockedDelete).toHaveBeenCalledWith('/api/v1/bookmarks/b');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(announcement()).toHaveTextContent('Removed Butter Chicken from Saved.');
    expect(screen.getByRole('link', { name: DAL.name })).toHaveFocus();
  });

  it('focuses the previous card after removing the last one', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER, CHICKEN])));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(CHICKEN.name));

    await waitFor(() => {
      expect(screen.getByRole('link', { name: PANEER.name })).toHaveFocus();
    });
  });

  it('shows the empty state, focused, after removing the only card', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER])));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(PANEER.name));

    expect(await emptyHeading()).toHaveFocus();
  });

  it('disables only the card being removed, and shows a failure only there', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER, CHICKEN])));
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(PANEER.name));

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(await within(first).findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(within(second).queryByRole('alert')).not.toBeInTheDocument();
    expect(remove(PANEER.name)).not.toHaveAttribute('aria-disabled');
    expect(names()).toEqual([PANEER.name, CHICKEN.name]);
  });

  it('keeps the cursor after a removal, so the next page is still right', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(savedPage([PANEER, CHICKEN], 'two')))
      .mockResolvedValueOnce(okResult(savedPage([DAL])));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(CHICKEN.name));
    await waitFor(() => {
      expect(names()).toEqual([PANEER.name]);
    });
    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: DAL.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/bookmarks?cursor=two');
    expect(names()).toEqual([PANEER.name, DAL.name]);
  });

  it('focuses Load more when every loaded card is gone but more exist', async () => {
    mockedGet.mockResolvedValue(okResult(savedPage([PANEER], 'two')));
    mockedDelete.mockResolvedValue(NO_CONTENT);
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(remove(PANEER.name));

    await waitFor(() => {
      expect(loadMore()).toHaveFocus();
    });
    expect(screen.queryByRole('heading', { name: 'No saved recipes yet' })).not.toBeInTheDocument();
  });
});
