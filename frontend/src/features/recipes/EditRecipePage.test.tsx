import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, putJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { okResult, problem } from '../submissions/testData';
import { EditRecipePage } from './EditRecipePage';
import { photo } from '../../components/photo/testData';
import { recipe, RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), putJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPut = vi.mocked(putJson);

function show() {
  return renderRoute(<EditRecipePage />, {
    path: '/recipes/:id/edit',
    url: `/recipes/${RECIPE_ID}/edit`,
  });
}

describe('EditRecipePage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPut.mockReset();
  });

  it('prefills every field from the recipe, without notes', async () => {
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    expect(await screen.findByLabelText('Recipe name')).toHaveValue('Paneer Butter Masala');
    expect(screen.getByRole('heading', { level: 1, name: 'Edit recipe' })).toBeVisible();
    expect(screen.getByRole('radio', { name: 'Veg' })).toBeChecked();
    expect(screen.getAllByRole('group', { name: /^Ingredient \d$/ })).toHaveLength(3);
    expect(screen.getByLabelText('Step 2')).toHaveValue('Add the paneer.');
    expect(screen.getByLabelText('Preparation minutes')).toHaveValue('10');
    expect(screen.getByLabelText('Cooking minutes')).toHaveValue('20');
    expect(screen.getByLabelText('Servings')).toHaveValue('Serves 4');
    expect(screen.queryByText('Notes from the analysis')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute(
      'href',
      `/recipes/${RECIPE_ID}`,
    );
  });

  it('saves the content with the loaded version and returns to the details', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(recipe()));
    mockedPut.mockResolvedValue(okResult(recipe({ version: 4 })));
    show();

    const name = await screen.findByLabelText('Recipe name');
    await user.clear(name);
    await user.type(name, 'Paneer masala');
    await user.clear(screen.getByLabelText('Preparation minutes'));
    await user.click(screen.getByRole('button', { name: 'Remove salt' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(mockedPut).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`, {
      name: 'Paneer masala',
      classification: 'VEG',
      ingredients: [
        { name: 'paneer', quantity: '200', unit: 'g' },
        { name: 'onions', quantity: 'two', unit: null },
      ],
      steps: ['Heat the butter.', 'Add the paneer.'],
      prepMinutes: null,
      cookMinutes: 20,
      servings: 'Serves 4',
      version: 3,
    });
    const location = await screen.findByTestId('location');
    expect(location).toHaveTextContent(`/recipes/${RECIPE_ID}`);
    expect(location).toHaveAttribute('data-state', JSON.stringify({ saved: true }));
  });

  it('shows field errors with the summary and keeps the edits', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(recipe()));
    mockedPut.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'name', code: 'REQUIRED', message: 'This field is required.' }],
      }),
    );
    show();

    await user.clear(await screen.findByLabelText('Recipe name'));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('link', { name: 'This field is required.' })).toBeVisible();
    expect(screen.getByLabelText('Recipe name')).toHaveValue('');
    expect(screen.getByLabelText('Recipe name')).toHaveAttribute('aria-invalid', 'true');
  });

  it('refuses minutes that are not a whole number without calling the server', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(recipe()));
    show();

    await user.type(await screen.findByLabelText('Cooking minutes'), 'x');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(mockedPut).not.toHaveBeenCalled();
    expect(screen.getByLabelText('Cooking minutes')).toHaveAttribute('aria-invalid', 'true');
  });

  it('keeps the edits on a conflict until the latest version is reloaded', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce(okResult(recipe()));
    mockedGet.mockResolvedValue(okResult(recipe({ name: 'Changed elsewhere', version: 4 })));
    mockedPut.mockResolvedValueOnce(problem(409, 'RECIPE_VERSION_CONFLICT'));
    mockedPut.mockResolvedValue(okResult(recipe({ version: 5 })));
    show();

    const name = await screen.findByLabelText('Recipe name');
    await user.clear(name);
    await user.type(name, 'My version');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('This recipe was changed somewhere else.')).toBeVisible();
    expect(screen.getByLabelText('Recipe name')).toHaveValue('My version');
    await user.click(screen.getByRole('button', { name: 'Reload latest version' }));

    expect(await screen.findByDisplayValue('Changed elsewhere')).toBeVisible();
    expect(screen.queryByText('This recipe was changed somewhere else.')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(mockedPut).toHaveBeenLastCalledWith(
      `/api/v1/recipes/${RECIPE_ID}`,
      expect.objectContaining({ version: 4 }),
    );
  });

  it('says so when the recipe was deleted while editing', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(recipe()));
    mockedPut.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    show();

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('This recipe no longer exists.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'My Recipes' })).toHaveAttribute('href', '/');
  });

  it('shows the not-found message for an unknown recipe', async () => {
    mockedGet.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    show();

    expect(await screen.findByText('This recipe could not be found.')).toBeVisible();
  });

  it('disables Save while saving', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(recipe()));
    mockedPut.mockReturnValue(new Promise(() => undefined));
    show();

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled();
  });
});

describe('EditRecipePage photo (008)', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('has no photo controls, even for a recipe with a photo', async () => {
    mockedGet.mockResolvedValue(okResult(recipe({ photo: photo() })));
    show();

    await screen.findByLabelText('Recipe name');

    expect(screen.queryByRole('button', { name: /photo/i })).not.toBeInTheDocument();
    expect(screen.queryByText('Finished-dish photo (optional)')).not.toBeInTheDocument();
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });
});
