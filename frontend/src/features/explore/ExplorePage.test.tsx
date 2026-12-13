import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { AuthContext } from '../../auth/authContext';
import { mockViewport, scrollIntoView } from '../../test/browserMocks';
import { makeAuth } from '../../test/renderRoute';
import { okResult, problem } from '../submissions/testData';
import { ExplorePage } from './ExplorePage';
import { expectCardPhoto, photo } from '../../components/photo/testData';
import { card, explorePage } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const PANEER = card({ id: 'a', name: 'Paneer Butter Masala' });
const CHICKEN = card({
  id: 'b',
  name: 'Butter Chicken',
  classification: 'NON_VEG',
  totalMinutes: null,
  creatorUsername: 'ravi',
});
const DAL = card({ id: 'c', name: 'Dal Tadka' });

const SIGNED_OUT = makeAuth({ status: 'signed-out', username: null });

function Probe() {
  const location = useLocation();
  return (
    <output data-testid="url" data-state={JSON.stringify(location.state ?? null)}>
      {location.pathname + location.search}
    </output>
  );
}

function show(url = '/explore', auth = SIGNED_OUT) {
  return render(
    <AuthContext value={auth}>
      <MemoryRouter initialEntries={[url]}>
        <Routes>
          <Route
            path="/explore"
            element={
              <>
                <ExplorePage />
                <Probe />
              </>
            }
          />
          <Route path="*" element={<Probe />} />
        </Routes>
      </MemoryRouter>
    </AuthContext>,
  );
}

const names = () =>
  screen.queryAllByRole('heading', { level: 2 }).map((heading) => heading.textContent);
const loadMore = () => screen.getByRole('button', { name: 'Load more' });
const announcement = () => screen.getByTestId('explore-announcement');

describe('ExplorePage', () => {
  beforeEach(() => {
    mockViewport({ narrow: false });
  });

  afterEach(() => {
    mockedGet.mockReset();
    vi.unstubAllGlobals();
  });

  it('is headed Explore and shows loading first', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER])));
    show();

    expect(screen.getByRole('heading', { level: 1, name: 'Explore' })).toBeInTheDocument();
    expect(screen.getByText('Recipes shared by CookNote cooks.')).toBeVisible();
    expect(screen.getByText('Loading recipes…')).toBeVisible();
    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
  });

  it('links each creator to their profile, apart from the recipe', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    expect(screen.getByRole('link', { name: 'ravi, view profile' })).toHaveAttribute(
      'href',
      '/cooks/ravi',
    );
    expect(screen.getByRole('link', { name: PANEER.name })).toHaveAttribute('href', '/recipes/a');
  });

  it('shows each recipe with classification, total time and creator', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(within(first).getByRole('link', { name: PANEER.name })).toHaveAttribute(
      'href',
      '/recipes/a',
    );
    expect(first).toHaveTextContent('Veg');
    expect(first).toHaveTextContent('Total 30 min');
    expect(first).toHaveTextContent('by asha_cooks');
    expect(second).toHaveTextContent('Non-veg');
    expect(second).toHaveTextContent('Total time not specified');
    expect(second).toHaveTextContent('by ravi');
  });

  it('shows each card thumbnail or the placeholder (008)', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([{ ...PANEER, photo: photo() }, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expectCardPhoto(first, photo());
    expectCardPhoto(second, null);
  });

  it('says when nothing has been shared yet', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([])));
    show();

    expect(await screen.findByText('No recipes have been shared yet.')).toBeVisible();
    expect(screen.queryByRole('link', { name: 'My Recipes' })).not.toBeInTheDocument();
  });

  it('tells a signed-in user how to share one', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([])));
    show('/explore', makeAuth());

    expect(
      await screen.findByText(/Make one of your recipes public from its page to share it here\./),
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'My Recipes' })).toHaveAttribute('href', '/');
  });

  it('adds the next page with Load more, keeps focus there, then moves it to the end', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'two')))
      .mockResolvedValueOnce(okResult(explorePage([CHICKEN], 'three')))
      .mockResolvedValueOnce(okResult(explorePage([DAL])));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/public/recipes?cursor=two');
    expect(loadMore()).toHaveFocus();
    expect(announcement()).toHaveTextContent('1 more recipe loaded');

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: DAL.name })).toBeVisible();
    expect(names()).toEqual([PANEER.name, CHICKEN.name, DAL.name]);
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
    expect(screen.getByTestId('explore-end')).toHaveTextContent('You’ve reached the end.');
    expect(screen.getByTestId('explore-end')).toHaveFocus();
    expect(announcement()).toHaveTextContent('1 more recipe loaded. You’ve reached the end.');
  });

  it('loads the next page by scrolling on a phone-width screen', async () => {
    mockViewport({ narrow: true });
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'two')))
      .mockResolvedValueOnce(okResult(explorePage([CHICKEN, DAL])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    scrollIntoView();

    expect(await screen.findByRole('link', { name: DAL.name })).toBeVisible();
    expect(announcement()).toHaveTextContent('2 more recipes loaded');
    // Scrolling must not pull focus down the page.
    expect(screen.getByTestId('explore-end')).not.toHaveFocus();
  });

  it('never loads the same page twice at once', async () => {
    mockViewport({ narrow: true });
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'two')))
      .mockReturnValue(new Promise(() => undefined));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(screen.getByRole('button', { name: 'Load more' }));
    scrollIntoView();
    await user.click(screen.getByRole('button', { name: 'Loading…' }));

    expect(mockedGet).toHaveBeenCalledTimes(2);
  });

  it('offers Try again when the first page fails', async () => {
    mockedGet
      .mockResolvedValueOnce({ kind: 'unreachable' })
      .mockResolvedValueOnce(okResult(explorePage([PANEER])));
    const user = userEvent.setup();
    show();

    await user.click(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
  });

  it('keeps what is shown when the next page fails, without retrying by itself', async () => {
    mockViewport({ narrow: true });
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'two')))
      .mockResolvedValue({ kind: 'unreachable' });
    show();
    await screen.findByRole('link', { name: PANEER.name });

    scrollIntoView();

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    scrollIntoView();
    expect(mockedGet).toHaveBeenCalledTimes(2);
    expect(screen.getByRole('link', { name: PANEER.name })).toBeVisible();
    expect(loadMore()).toBeVisible();
  });

  const searchField = () => screen.getByRole('searchbox', { name: 'Search recipes' });
  const url = () => screen.getByTestId('url').textContent;

  it('fills the search and filter from the address', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER])));
    show('/explore?q=butter&type=veg');
    await screen.findByRole('link', { name: PANEER.name });

    expect(searchField()).toHaveValue('butter');
    expect(screen.getByRole('radio', { name: 'Veg' })).toBeChecked();
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/public/recipes?q=butter&classification=VEG');
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
  });

  it('searches 300 ms after the last keystroke and writes the address', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER])));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.type(searchField(), 'dal');
    expect(url()).toBe('/explore');

    await waitFor(() => {
      expect(url()).toBe('/explore?q=dal');
    });
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/public/recipes?q=dal');
    // One request for the first page and one for the finished word, none per keystroke.
    expect(mockedGet).toHaveBeenCalledTimes(2);
  });

  it('filters with the Show options and announces the count', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER, CHICKEN])))
      .mockResolvedValueOnce(okResult(explorePage([CHICKEN])));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });
    expect(announcement()).toHaveTextContent('2 recipes shown');

    await user.click(screen.getByRole('radio', { name: 'Non-veg' }));

    await waitFor(() => {
      expect(announcement()).toHaveTextContent('1 recipe shown');
    });
    expect(url()).toBe('/explore?type=nonveg');
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/public/recipes?classification=NON_VEG');
    expect(names()).toEqual([CHICKEN.name]);
  });

  it('keeps the search when loading more', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'two')))
      .mockResolvedValueOnce(okResult(explorePage([CHICKEN])));
    const user = userEvent.setup();
    show('/explore?q=butter');
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/public/recipes?q=butter&cursor=two');
  });

  it('says when nothing matches, and clears back to everything', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([])))
      .mockResolvedValueOnce(okResult(explorePage([PANEER])));
    const user = userEvent.setup();
    show('/explore?q=biryani&type=veg');

    expect(await screen.findByText('No recipes match your search.')).toBeVisible();
    expect(screen.queryByText('No recipes have been shared yet.')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Clear search and filters' }));

    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(url()).toBe('/explore');
    expect(searchField()).toHaveValue('');
    expect(searchField()).toHaveFocus();
    expect(screen.getByRole('radio', { name: 'All' })).toBeChecked();
  });

  it('hands the query to the recipe screen, so it can come back to it', async () => {
    mockedGet.mockResolvedValue(okResult(explorePage([PANEER])));
    const user = userEvent.setup();
    show('/explore?q=butter');

    await user.click(await screen.findByRole('link', { name: PANEER.name }));

    expect(screen.getByTestId('url')).toHaveTextContent('/recipes/a');
    expect(screen.getByTestId('url')).toHaveAttribute(
      'data-state',
      JSON.stringify({ exploreSearch: '?q=butter' }),
    );
  });

  it('starts again from the first page when the cursor is refused', async () => {
    mockedGet
      .mockResolvedValueOnce(okResult(explorePage([PANEER], 'stale')))
      .mockResolvedValueOnce(
        problem(400, 'VALIDATION_FAILED', {
          errors: [{ field: 'cursor', code: 'INVALID', message: 'Not valid.' }],
        }),
      )
      .mockResolvedValueOnce(okResult(explorePage([DAL])));
    const user = userEvent.setup();
    show();
    await screen.findByRole('link', { name: PANEER.name });

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: DAL.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/public/recipes');
    expect(names()).toEqual([DAL.name]);
  });
});
