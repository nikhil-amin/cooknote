import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { MINUTES_INVALID, parseMinutes } from '../../components/recipe-editor/recipeForm';
import { NOTES_HINT } from './NotesEditor';
import { ReviewPage } from './ReviewPage';
import { failed, ID, okResult, problem, ready, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);

function show() {
  return renderRoute(<ReviewPage />, {
    path: '/submissions/:id/review',
    url: `/submissions/${ID}/review`,
  });
}

describe('ReviewPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
  });

  it('prefills every field from the draft', async () => {
    mockedGet.mockResolvedValue(okResult(ready()));
    show();

    expect(await screen.findByLabelText('Recipe name')).toHaveValue('Paneer curry');
    expect(screen.getByRole('radio', { name: 'Veg' })).toBeChecked();
    expect(screen.getAllByRole('group', { name: /^Ingredient \d$/ })).toHaveLength(3);
    expect(screen.getByLabelText('Step 1')).toHaveValue('Chop the onions.');
    expect(screen.getByLabelText('Preparation minutes')).toHaveValue('');
    expect(screen.getByLabelText('Preparation minutes')).toHaveAccessibleDescription(
      'Empty means Not specified.',
    );
    expect(screen.getByLabelText('Cooking minutes')).toHaveValue('20');
    expect(screen.getByLabelText('Servings')).toHaveValue('');
    expect(screen.getByLabelText('Note 1')).toHaveValue('Quantity of salt not given.');
    expect(screen.getByText(NOTES_HINT)).toBeVisible();
    expect(screen.getByText('Your original text')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Cancel' })).toHaveAttribute(
      'href',
      `/submissions/${ID}`,
    );
  });

  it('saves the edited values in order, without notes, with empty minutes as null', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(ready()));
    mockedPost.mockResolvedValue(
      okResult(
        { recipeId: 'r-1', submission: submission({ status: 'SAVED', recipeId: 'r-1' }) },
        201,
      ),
    );
    show();

    const name = await screen.findByLabelText('Recipe name');
    await user.clear(name);
    await user.type(name, 'Paneer masala');
    await user.click(screen.getByRole('radio', { name: 'Non-veg' }));
    await user.click(screen.getByRole('button', { name: 'Move up paneer' }));
    await user.click(screen.getByRole('button', { name: 'Remove salt' }));
    await user.click(screen.getByRole('button', { name: 'Remove step 2' }));
    await user.clear(screen.getByLabelText('Cooking minutes'));
    await user.type(screen.getByLabelText('Servings'), 'Serves 4');
    await user.clear(screen.getByLabelText('Note 1'));
    await user.type(screen.getByLabelText('Note 1'), 'Edited note');
    await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

    expect(mockedPost).toHaveBeenCalledWith(`/api/v1/submissions/${ID}/recipe`, {
      name: 'Paneer masala',
      classification: 'NON_VEG',
      ingredients: [
        { name: 'paneer', quantity: '200', unit: 'g' },
        { name: 'onions', quantity: 'two', unit: null },
      ],
      steps: ['Chop the onions.'],
      prepMinutes: null,
      cookMinutes: null,
      servings: 'Serves 4',
    });
    expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
  });

  it('refuses minutes that are not a whole number without sending', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(ready()));
    show();

    await user.type(await screen.findByLabelText('Preparation minutes'), '1.5');
    await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

    expect(screen.getByLabelText('Preparation minutes')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getAllByText(MINUTES_INVALID).length).toBeGreaterThan(0);
    expect(mockedPost).not.toHaveBeenCalled();
  });

  it('puts 400 path errors on the right row and in the summary, keeping the edits', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(ready()));
    mockedPost.mockResolvedValue(
      problem(400, 'VALIDATION_FAILED', {
        errors: [
          { field: 'ingredients[1].name', code: 'REQUIRED', message: 'Enter the ingredient name.' },
          { field: 'steps[0]', code: 'TOO_LONG', message: 'Use 2,000 characters or fewer.' },
        ],
      }),
    );
    show();

    const second = await screen.findByRole('group', { name: 'Ingredient 2' });
    await user.clear(within(second).getByLabelText('Name'));
    await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

    expect(
      await screen.findByRole('heading', { name: 'Please check the following' }),
    ).toBeVisible();
    expect(within(second).getByLabelText('Name')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Step 1')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByRole('link', { name: 'Enter the ingredient name.' })).toBeVisible();
    expect(screen.getByLabelText('Recipe name')).toHaveValue('Paneer curry');
  });

  it('goes to the saved confirmation when the recipe was already saved', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(ready()));
    mockedPost.mockResolvedValue(problem(409, 'SUBMISSION_ALREADY_SAVED', { recipeId: 'r-1' }));
    show();

    await user.click(await screen.findByRole('button', { name: 'Save Recipe' }));

    expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
  });

  it('keeps the edits and explains when the server cannot be reached', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(okResult(ready()));
    mockedPost.mockResolvedValue({ kind: 'unreachable' });
    show();

    await user.type(await screen.findByLabelText('Servings'), 'Two');
    await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

    expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
    expect(screen.getByLabelText('Servings')).toHaveValue('Two');
  });

  it('redirects to the submission when it is not ready', async () => {
    mockedGet.mockResolvedValue(okResult(failed()));
    show();

    expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
  });

  it('shows the not-found message', async () => {
    mockedGet.mockResolvedValue(problem(404, 'SUBMISSION_NOT_FOUND'));
    show();

    expect(await screen.findByText('This submission could not be found.')).toBeVisible();
  });
});

describe('parseMinutes', () => {
  it.each([
    ['', null],
    ['  ', null],
    ['0', 0],
    [' 45 ', 45],
    ['1.5', 'invalid'],
    ['-3', 'invalid'],
    ['ten', 'invalid'],
  ])('parses %j as %j', (value, expected) => {
    expect(parseMinutes(value)).toBe(expected);
  });
});
