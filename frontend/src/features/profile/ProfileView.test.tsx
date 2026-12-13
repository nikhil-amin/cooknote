import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, getJson } from '../../api/client';
import { mockViewport, scrollIntoView } from '../../test/browserMocks';
import { card } from '../explore/testData';
import { okResult, problem } from '../submissions/testData';
import { ProfileView } from './ProfileView';
import { expectCardPhoto, photo } from '../../components/photo/testData';
import { profileRecipes, profileSummary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const SUMMARY = '/api/v1/public/profiles/ASHA_COOKS';
const RECIPES = `${SUMMARY}/recipes`;
// Further pages are asked for by the username as the server spells it.
const MORE = '/api/v1/public/profiles/asha_cooks/recipes?cursor=c1';
const PANEER = card({ id: 'a', name: 'Paneer Butter Masala' });
const CHICKEN = card({
  id: 'b',
  name: 'Butter Chicken',
  classification: 'NON_VEG',
  totalMinutes: null,
});

/** Answers each address with the next of its results, repeating the last one. */
function answer(results: Record<string, ApiResult<unknown>[]>) {
  mockedGet.mockImplementation((path) => {
    const queue = results[path];
    const next = queue !== undefined && queue.length > 1 ? queue.shift() : queue?.[0];
    return Promise.resolve((next ?? { kind: 'unreachable' }) as ApiResult<never>);
  });
}

function loaded(count: number, items = [PANEER], nextCursor: string | null = null) {
  return {
    [SUMMARY]: [okResult(profileSummary({ publishedRecipeCount: count }))],
    [RECIPES]: [okResult(profileRecipes(items, nextCursor))],
  };
}

function Probe() {
  const location = useLocation();
  return (
    <output data-testid="url" data-state={JSON.stringify(location.state ?? null)}>
      {location.pathname}
    </output>
  );
}

function show() {
  return render(
    <MemoryRouter initialEntries={['/cooks/ASHA_COOKS']}>
      <Routes>
        <Route path="/cooks/:username" element={<ProfileView username="ASHA_COOKS" />} />
        <Route path="*" element={<Probe />} />
      </Routes>
    </MemoryRouter>,
  );
}

const heading = () => screen.findByRole('heading', { level: 1, name: 'asha_cooks' });
const loadMore = () => screen.getByRole('button', { name: 'Load more' });
const announcement = () => screen.getByTestId('profile-announcement');

describe('ProfileView', () => {
  beforeEach(() => {
    mockViewport({ narrow: false });
  });

  afterEach(() => {
    mockedGet.mockReset();
    vi.unstubAllGlobals();
  });

  it('says it is loading', async () => {
    answer(loaded(1));
    show();

    expect(screen.getByText('Loading profile…')).toHaveAttribute('role', 'status');
    expect(await heading()).toBeVisible();
  });

  it('heads the page with the username as the server spells it, focused', async () => {
    answer(loaded(1));
    show();

    expect(await heading()).toHaveFocus();
    expect(document.title).toBe('asha_cooks · CookNote');
    expect(screen.getByText('1 published recipe')).toBeVisible();
  });

  it.each([
    [0, '0 published recipes'],
    [12, '12 published recipes'],
  ])('counts %i recipes in words', async (count, text) => {
    answer(loaded(count, []));
    show();

    expect(await screen.findByText(text)).toBeVisible();
  });

  it('lists each recipe without a creator line and remembers where it was opened', async () => {
    const user = userEvent.setup();
    answer(loaded(2, [PANEER, CHICKEN]));
    show();
    await heading();

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(first).toHaveTextContent('Veg');
    expect(first).toHaveTextContent('Total 30 min');
    expect(first).not.toHaveTextContent('by ');
    expect(within(first).getAllByRole('link')).toHaveLength(1);
    expect(second).toHaveTextContent('Non-veg');
    expect(second).toHaveTextContent('Total time not specified');
    expect(screen.getByText('You’ve reached the end.')).toBeVisible();

    await user.click(screen.getByRole('link', { name: PANEER.name }));

    expect(screen.getByTestId('url')).toHaveTextContent('/recipes/a');
    expect(screen.getByTestId('url')).toHaveAttribute(
      'data-state',
      JSON.stringify({ fromProfile: 'asha_cooks' }),
    );
  });

  it('shows each card thumbnail or the placeholder (008)', async () => {
    answer(loaded(2, [{ ...PANEER, photo: photo() }, CHICKEN]));
    show();
    await heading();

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expectCardPhoto(first, photo());
    expectCardPhoto(second, null);
  });

  it('says when nothing has been published', async () => {
    answer(loaded(0, []));
    show();

    expect(await screen.findByText('asha_cooks hasn’t published any recipes yet.')).toBeVisible();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
    expect(screen.queryByText('You’ve reached the end.')).not.toBeInTheDocument();
  });

  it('loads more, announces them and moves focus to the end', async () => {
    const user = userEvent.setup();
    answer({
      ...loaded(2, [PANEER], 'c1'),
      [MORE]: [okResult(profileRecipes([CHICKEN]))],
    });
    show();
    await heading();

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
    expect(announcement()).toHaveTextContent('1 more recipe loaded');
    expect(screen.getByText('You’ve reached the end.')).toHaveFocus();
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });

  it('loads more on its own near the end on a phone', async () => {
    mockViewport({ narrow: true });
    answer({
      ...loaded(2, [PANEER], 'c1'),
      [MORE]: [okResult(profileRecipes([CHICKEN]))],
    });
    show();
    await heading();

    scrollIntoView();

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
  });

  it('keeps the loaded cards when more cannot be loaded, and can try again', async () => {
    const user = userEvent.setup();
    answer({
      ...loaded(2, [PANEER], 'c1'),
      [MORE]: [{ kind: 'unreachable' }, okResult(profileRecipes([CHICKEN]))],
    });
    show();
    await heading();

    await user.click(loadMore());

    expect(await screen.findByText(/can’t reach its server/i)).toBeVisible();
    expect(screen.getByRole('link', { name: PANEER.name })).toBeVisible();

    await user.click(loadMore());

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
  });

  it('shows the profile as not found when it goes while loading more', async () => {
    const user = userEvent.setup();
    answer({
      ...loaded(2, [PANEER], 'c1'),
      [MORE]: [problem(404, 'PROFILE_NOT_FOUND')],
    });
    show();
    await heading();

    await user.click(loadMore());

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Profile not found' }),
    ).toBeVisible();
  });

  it.each([SUMMARY, RECIPES])('shows not found for a 404 from %s', async (path) => {
    answer({ ...loaded(1), [path]: [problem(404, 'PROFILE_NOT_FOUND')] });
    show();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Profile not found' }),
    ).toBeVisible();
    expect(screen.getByText('This profile doesn’t exist or is no longer available.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Go to Explore' })).toHaveAttribute('href', '/explore');
  });

  it('explains an error and tries again', async () => {
    const user = userEvent.setup();
    const ok = loaded(1);
    answer({
      ...ok,
      [SUMMARY]: [{ kind: 'unreachable' }, okResult(profileSummary())],
    });
    show();

    expect(await screen.findByText(/can’t reach its server/i)).toBeVisible();

    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await heading()).toBeVisible();
  });
});
