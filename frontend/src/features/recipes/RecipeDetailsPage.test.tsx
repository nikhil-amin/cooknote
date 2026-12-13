import { render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { okResult, problem } from '../submissions/testData';
import { RecipeDetailsPage } from './RecipeDetailsPage';
import { photo } from '../../components/photo/testData';
import { recipe, RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

function State() {
  return <output data-testid="state">{JSON.stringify(useLocation().state ?? null)}</output>;
}

function show(state: unknown = null) {
  return render(
    <MemoryRouter initialEntries={[{ pathname: `/recipes/${RECIPE_ID}`, state }]}>
      <Routes>
        <Route
          path="/recipes/:id"
          element={
            <>
              <RecipeDetailsPage notFound={<p>Not the owner’s recipe</p>} />
              <State />
            </>
          }
        />
      </Routes>
    </MemoryRouter>,
  );
}

/** The value shown for a term of the facts list. */
function fact(term: string): string | null | undefined {
  return screen.queryByText(term, { selector: 'dt' })?.nextElementSibling?.textContent;
}

describe('RecipeDetailsPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('shows every fact under the recipe name', async () => {
    mockedGet.mockResolvedValue(
      okResult(recipe({ prepMinutes: 10, cookMinutes: 80, totalMinutes: 90 })),
    );
    show();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Paneer Butter Masala' }),
    ).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`);
    expect(fact('Classification')).toBe('Veg');
    expect(fact('Preparation time')).toBe('10 minutes');
    expect(fact('Cooking time')).toBe('1 hour 20 minutes');
    expect(fact('Total time')).toBe('1 hour 30 minutes');
    expect(fact('Servings')).toBe('Serves 4');
    const ingredients = screen.getByRole('list', { name: 'Ingredients' });
    expect(
      within(ingredients)
        .getAllByRole('listitem')
        .map((item) => item.textContent),
    ).toEqual(['200 g paneer', 'two onions', 'salt']);
    const steps = screen.getByRole('list', { name: 'Steps' });
    expect(steps.tagName).toBe('OL');
    expect(
      within(steps)
        .getAllByRole('listitem')
        .map((item) => item.textContent),
    ).toEqual(['Heat the butter.', 'Add the paneer.']);
    expect(screen.getByText(/^Created/).querySelector('time')).toHaveAttribute(
      'datetime',
      '2026-12-01T09:15:02Z',
    );
    expect(screen.getByText(/^Last updated/).querySelector('time')).toHaveAttribute(
      'datetime',
      '2026-12-10T09:20:11Z',
    );
  });

  it('says Not specified for missing times and leaves out missing servings', async () => {
    mockedGet.mockResolvedValue(
      okResult(
        recipe({
          classification: 'NON_VEG',
          prepMinutes: 0,
          cookMinutes: null,
          totalMinutes: null,
          servings: null,
        }),
      ),
    );
    show();
    await screen.findByRole('heading', { level: 1, name: 'Paneer Butter Masala' });

    expect(fact('Classification')).toBe('Non-veg');
    expect(fact('Preparation time')).toBe('0 minutes');
    expect(fact('Cooking time')).toBe('Not specified');
    expect(fact('Total time')).toBe('Not specified');
    expect(fact('Servings')).toBeUndefined();
  });

  it('hands over when the user has no recipe with this ID', async () => {
    mockedGet.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    show();

    expect(await screen.findByText('Not the owner’s recipe')).toBeVisible();
  });

  it('shows when a public recipe was published', async () => {
    mockedGet.mockResolvedValue(
      okResult(recipe({ visibility: 'PUBLIC', publishedAt: '2026-12-11T08:00:00Z' })),
    );
    show();
    await screen.findByRole('heading', { level: 1, name: 'Paneer Butter Masala' });

    expect(screen.getByText(/^Published/).querySelector('time')).toHaveAttribute(
      'datetime',
      '2026-12-11T08:00:00Z',
    );
  });

  it('shows no published date for a private recipe', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();
    await screen.findByRole('heading', { level: 1, name: 'Paneer Butter Masala' });

    expect(screen.queryByText(/^Published/)).not.toBeInTheDocument();
  });

  it('explains when the recipe cannot be loaded', async () => {
    mockedGet.mockResolvedValue({ kind: 'unreachable' });
    show();

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
  });

  it('goes back to the list with its query', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show({ listSearch: '?q=butter&type=veg' });

    expect(await screen.findByRole('link', { name: 'Back to My Recipes' })).toHaveAttribute(
      'href',
      '/?q=butter&type=veg',
    );
  });

  it('goes back to the plain list when opened directly', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    expect(await screen.findByRole('link', { name: 'Back to My Recipes' })).toHaveAttribute(
      'href',
      '/',
    );
  });

  it('links to Edit', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    expect(await screen.findByRole('link', { name: 'Edit' })).toHaveAttribute(
      'href',
      `/recipes/${RECIPE_ID}/edit`,
    );
  });

  it('offers Delete', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    expect(await screen.findByRole('button', { name: 'Delete' })).toBeVisible();
  });

  it('confirms saved changes once and keeps the list query', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show({ saved: true, listSearch: '?sort=name' });

    expect(await screen.findByText('Changes saved.')).toHaveAttribute('role', 'status');
    await waitFor(() => {
      expect(screen.getByTestId('state')).toHaveTextContent('{"listSearch":"?sort=name"}');
    });
    expect(screen.getByText('Changes saved.')).toBeVisible();
  });

  it('shows the photo section to the owner between the heading and the recipe', async () => {
    mockedGet.mockResolvedValue(okResult(recipe({ photo: photo() })));
    show();

    const image = await screen.findByRole('img', { name: 'Photo of Paneer Butter Masala' });
    expect(image).toHaveAttribute('src', photo().displayUrl);
    expect(screen.getByRole('button', { name: 'Replace photo' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove photo' })).toBeInTheDocument();
    const heading = screen.getByRole('heading', { level: 1 });
    const facts = screen.getByText('Classification', { selector: 'dt' });
    expect(heading.compareDocumentPosition(image) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(image.compareDocumentPosition(facts) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('offers Add photo when the recipe has none', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    expect(await screen.findByRole('button', { name: 'Add photo' })).toBeVisible();
    expect(screen.getByTestId('photo-placeholder')).toBeInTheDocument();
  });
});
