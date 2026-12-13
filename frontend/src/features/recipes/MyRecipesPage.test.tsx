import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation, useNavigate } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { listSubmissions } from '../submissions/submissionsApi';
import { entries, entry, okResult, problem } from '../submissions/testData';
import { MyRecipesPage } from './MyRecipesPage';
import { expectCardPhoto, photo } from '../../components/photo/testData';
import { page, summary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn(() => new Promise(() => undefined)) };
});

// The unfinished entries have their own call, so getJson stays the recipe list only.
vi.mock('../submissions/submissionsApi', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../submissions/submissionsApi')>();
  return { ...actual, listSubmissions: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

/** The value under `label` in a card's information strip. */
function stripValue(card: HTMLElement, label: string): HTMLElement {
  const value = within(card).getByText(label, { selector: 'dt' }).nextElementSibling;
  if (!(value instanceof HTMLElement)) {
    throw new Error(`No value for ${label}`);
  }
  return value;
}
const mockedEntries = vi.mocked(listSubmissions);

const unfinished = (items = [entry({ id: 'dal', title: 'Dal' })]) => ({
  ok: true as const,
  value: entries(items),
});

const PANEER = summary({ id: 'a', name: 'Paneer Butter Masala' });
const CHICKEN = summary({
  id: 'b',
  name: 'Butter Chicken',
  classification: 'NON_VEG',
  totalMinutes: null,
});

/** The current URL and history state, next to the page, so URL changes can be asserted. */
function Probe() {
  const location = useLocation();
  const navigate = useNavigate();
  return (
    <>
      <output data-testid="url" data-state={JSON.stringify(location.state ?? null)}>
        {location.pathname + location.search}
      </output>
      <button type="button" onClick={() => void navigate(-1)}>
        history back
      </button>
      <button type="button" onClick={() => void navigate('/')}>
        go home
      </button>
    </>
  );
}

function show(entries: (string | { pathname: string; state: unknown })[] = ['/']) {
  return render(
    <MemoryRouter initialEntries={entries} initialIndex={entries.length - 1}>
      <Routes>
        <Route
          path="/"
          element={
            <>
              <MyRecipesPage />
              <Probe />
            </>
          }
        />
        <Route path="*" element={<Probe />} />
      </Routes>
    </MemoryRouter>,
  );
}

const url = () => screen.getByTestId('url').textContent;

describe('MyRecipesPage', () => {
  beforeEach(() => {
    mockedEntries.mockResolvedValue(unfinished([]));
  });

  afterEach(() => {
    mockedGet.mockReset();
    mockedEntries.mockReset();
  });

  it('is headed My Recipes and shows the entries in review above the recipes', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    mockedEntries.mockResolvedValue(unfinished());
    show();

    expect(screen.getByRole('heading', { level: 1, name: 'My Recipes' })).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'In review (1)' })).toBeVisible();
    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(screen.queryByRole('link', { name: /pending/i })).not.toBeInTheDocument();
  });

  it('shows only the entries, without search or empty message, before the first recipe', async () => {
    mockedGet.mockResolvedValue(okResult(page([])));
    mockedEntries.mockResolvedValue(unfinished());
    show();

    expect(await screen.findByRole('link', { name: /Dal/ })).toBeVisible();
    await waitFor(() => {
      expect(screen.getByText('Search recipes')).not.toBeVisible();
    });
    expect(screen.queryByText('You haven’t saved any recipes yet.')).not.toBeInTheDocument();
  });

  it('hides the entries while searching', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    mockedEntries.mockResolvedValue(unfinished());
    show(['/?q=butter']);

    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(screen.queryByRole('heading', { name: /In review/ })).not.toBeInTheDocument();
  });

  it('reads the recipes again when an entry has become one', async () => {
    mockedGet.mockResolvedValueOnce(okResult(page([PANEER])));
    mockedGet.mockResolvedValue(okResult(page([CHICKEN, PANEER])));
    mockedEntries.mockResolvedValueOnce(unfinished()).mockResolvedValue(unfinished([]));
    show();

    expect(
      await screen.findByRole('link', { name: CHICKEN.name }, { timeout: 3000 }),
    ).toBeVisible();
    expect(screen.queryByRole('heading', { name: /In review/ })).not.toBeInTheDocument();
  });

  it('says in words whether each recipe is Public or Private', async () => {
    mockedGet.mockResolvedValue(okResult(page([{ ...PANEER, visibility: 'PUBLIC' }, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(within(first).getByRole('button', { name: `Public: ${PANEER.name}` })).toHaveTextContent(
      'Public',
    );
    expect(
      within(second).getByRole('button', { name: `Private: ${CHICKEN.name}` }),
    ).toHaveTextContent('Private');
  });

  it('does not open the recipe when its switch is used', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    const user = userEvent.setup();
    show();

    // jsdom cannot show the dialog, and this request is left unanswered: only the URL matters.
    await user.click(await screen.findByRole('button', { name: `Private: ${PANEER.name}` }));

    expect(url()).toBe('/');
  });

  it('shows loading, then a card per recipe', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER, CHICKEN])));
    show();
    expect(screen.getByText('Loading recipes…')).toBeVisible();

    const link = await screen.findByRole('link', { name: PANEER.name });
    expect(link).toHaveAttribute('href', '/recipes/a');
    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expect(within(first).getByText('Veg')).toBeVisible();
    expect(stripValue(first, 'Total')).toHaveTextContent('30 min');
    expect(stripValue(first, 'Updated').querySelector('time')).toHaveAttribute(
      'datetime',
      PANEER.updatedAt,
    );
    expect(within(second).getByText('Non-veg')).toBeVisible();
    // 011: a missing total reads "Not given" in the card strip (owner-approved copy, research R10).
    expect(stripValue(second, 'Total')).toHaveTextContent('Not given');
    expect(screen.getByText('2 recipes shown')).toHaveAttribute('role', 'status');
  });

  it('shows each card thumbnail or the placeholder (008)', async () => {
    mockedGet.mockResolvedValue(okResult(page([{ ...PANEER, photo: photo() }, CHICKEN])));
    show();
    await screen.findByRole('link', { name: PANEER.name });

    const [first, second] = screen.getAllByRole('listitem') as [HTMLElement, HTMLElement];
    expectCardPhoto(first, photo());
    expectCardPhoto(second, null);
  });

  it('offers Add Recipe when there are no recipes at all', async () => {
    mockedGet.mockResolvedValue(okResult(page([])));
    show();

    expect(await screen.findByText('You haven’t saved any recipes yet.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Add Recipe' })).toHaveAttribute(
      'href',
      '/recipes/new',
    );
  });

  it('explains a failure and tries again', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce({ kind: 'unreachable' });
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show();

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
  });

  it('appends the next page on Load more and keeps focus on the button', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce(okResult(page([PANEER], true)));
    mockedGet.mockResolvedValueOnce(okResult(page([CHICKEN], true, 1)));
    show();

    const more = await screen.findByRole('button', { name: 'Load more' });
    await user.click(more);

    expect(await screen.findByRole('link', { name: CHICKEN.name })).toBeVisible();
    expect(screen.getByRole('link', { name: PANEER.name })).toBeVisible();
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/recipes?page=1&size=20');
    expect(screen.getByRole('button', { name: 'Load more' })).toHaveFocus();
    expect(screen.getByText('2 recipes shown')).toBeInTheDocument();
  });

  it('reads the controls from the URL', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show(['/?q=butter&type=veg&sort=name']);

    expect(screen.getByRole('search')).toBeInTheDocument();
    expect(screen.getByLabelText('Search recipes')).toHaveValue('butter');
    expect(screen.getByRole('radio', { name: 'Veg' })).toBeChecked();
    expect(screen.getByLabelText('Sort by')).toHaveValue('name');
    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith(
      '/api/v1/recipes?q=butter&classification=VEG&sort=name&page=0&size=20',
    );
  });

  it('writes the filter and sort to the URL', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show();

    await user.click(screen.getByRole('radio', { name: 'Non-veg' }));
    await user.selectOptions(screen.getByLabelText('Sort by'), 'Oldest first');

    expect(url()).toBe('/?type=nonveg&sort=oldest');
    await waitFor(() => {
      expect(mockedGet).toHaveBeenLastCalledWith(
        '/api/v1/recipes?classification=NON_VEG&sort=oldest&page=0&size=20',
      );
    });
    await user.click(screen.getByRole('radio', { name: 'All' }));
    await user.selectOptions(screen.getByLabelText('Sort by'), 'Recently updated');
    expect(url()).toBe('/');
  });

  it('searches once, after typing pauses, without adding history entries', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show(['/elsewhere', '/']);
    await screen.findByRole('link', { name: PANEER.name });

    await user.type(screen.getByLabelText('Search recipes'), 'butter');

    await waitFor(() => {
      expect(url()).toBe('/?q=butter');
    });
    await waitFor(() => {
      expect(mockedGet).toHaveBeenCalledTimes(2);
    });
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/recipes?q=butter&page=0&size=20');
    await user.click(screen.getByRole('button', { name: 'history back' }));
    expect(url()).toBe('/elsewhere');
  });

  it('empties the search field when the URL loses the search', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show(['/?q=butter']);

    await user.click(screen.getByRole('button', { name: 'go home' }));

    expect(screen.getByLabelText('Search recipes')).toHaveValue('');
  });

  it('offers to clear a search with no results and returns to the search field', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce(okResult(page([])));
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show(['/?q=zzz&type=veg&sort=name']);

    expect(await screen.findByText('No recipes match your search.')).toBeVisible();
    expect(screen.getByText('No recipes match')).toHaveAttribute('role', 'status');
    await user.click(screen.getByRole('button', { name: 'Clear search and filters' }));

    expect(url()).toBe('/');
    expect(screen.getByLabelText('Search recipes')).toHaveValue('');
    expect(screen.getByLabelText('Search recipes')).toHaveFocus();
    expect(await screen.findByRole('link', { name: PANEER.name })).toBeVisible();
    expect(screen.getByText('1 recipe shown')).toBeInTheDocument();
  });

  it('passes the query to the details, so Back to My Recipes can restore it', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show(['/?q=butter']);

    await user.click(await screen.findByRole('link', { name: PANEER.name }));

    expect(url()).toBe('/recipes/a');
    expect(screen.getByTestId('url')).toHaveAttribute(
      'data-state',
      JSON.stringify({ listSearch: '?q=butter' }),
    );
  });

  it('announces a deletion once and forgets it', async () => {
    mockedGet.mockResolvedValue(okResult(page([PANEER])));
    show([{ pathname: '/', state: { flash: 'Recipe deleted.' } }]);

    expect(screen.getByText('Recipe deleted.')).toHaveAttribute('role', 'status');
    // The history entry no longer carries it, so a reload cannot show it again.
    await waitFor(() => {
      expect(screen.getByTestId('url')).toHaveAttribute('data-state', 'null');
    });
    expect(screen.getByText('Recipe deleted.')).toBeVisible();
  });

  it('shows a load error for a problem response', async () => {
    mockedGet.mockResolvedValue(problem(500, 'SOMETHING'));
    show();

    expect(await screen.findByRole('button', { name: 'Try again' })).toBeVisible();
  });
});
