import { fireEvent, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, getJson, postJson, postMultipart } from '../../api/client';
import { PHOTO_MESSAGES } from '../../components/photo/photoMessages';
import { photoFile } from '../../components/photo/testData';
import { renderRoute } from '../../test/renderRoute';
import { MINUTES_INVALID, parseMinutes } from '../../components/recipe-editor/recipeForm';
import { NOTES_HINT } from './NotesEditor';
import { ReviewPage } from './ReviewPage';
import { failed, ID, okResult, problem, ready, submission } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn(), postMultipart: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);
const mockedMultipart = vi.mocked(postMultipart);

function show() {
  return renderRoute(<ReviewPage />, {
    path: '/submissions/:id/review',
    url: `/submissions/${ID}/review`,
  });
}

describe('ReviewPage', () => {
  beforeEach(() => {
    vi.stubGlobal(
      'URL',
      Object.assign(URL, {
        createObjectURL: (file: File) => `blob:${file.name}`,
        revokeObjectURL: () => undefined,
      }),
    );
  });

  afterEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
    mockedMultipart.mockReset();
    vi.unstubAllGlobals();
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

  describe('with a photo (008)', () => {
    const saved = () =>
      okResult(
        { recipeId: 'r-1', submission: submission({ status: 'SAVED', recipeId: 'r-1' }) },
        201,
      );

    async function choosePhoto(file = photoFile('dish.jpg')) {
      const input = await screen.findByLabelText('Finished-dish photo (optional)', {
        selector: 'input',
      });
      fireEvent.change(input, { target: { files: [file] } });
      return file;
    }

    it('sends JSON as before when no photo is chosen', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(ready()));
      mockedPost.mockResolvedValue(saved());
      show();

      await user.click(await screen.findByRole('button', { name: 'Save Recipe' }));

      expect(mockedPost).toHaveBeenCalledTimes(1);
      expect(mockedMultipart).not.toHaveBeenCalled();
    });

    it('sends one multipart request with the recipe and the photo', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(ready()));
      mockedMultipart.mockResolvedValue(saved());
      show();
      const file = await choosePhoto();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(mockedPost).not.toHaveBeenCalled();
      expect(mockedMultipart).toHaveBeenCalledTimes(1);
      const [path, form] = mockedMultipart.mock.calls[0] ?? [];
      expect(path).toBe(`/api/v1/submissions/${ID}/recipe`);
      expect(form?.get('photo')).toBe(file);
      const recipe = form?.get('recipe') as Blob;
      expect(recipe.type).toBe('application/json');
      expect(JSON.parse(await recipe.text())).toMatchObject({ name: 'Paneer curry' });
      expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
    });

    it('announces the save and disables the controls while it runs', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(ready()));
      let finish: (value: ApiResult<never>) => void = () => undefined;
      mockedMultipart.mockReturnValue(
        new Promise((resolve) => {
          finish = resolve;
        }),
      );
      show();
      await choosePhoto();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(screen.getByRole('button', { name: 'Saving…' })).toBeDisabled();
      expect(screen.getByText('Saving recipe and photo…')).toHaveAttribute('role', 'status');
      expect(screen.getByRole('button', { name: 'Choose a different photo' })).toBeDisabled();
      expect(screen.getByRole('button', { name: 'Remove photo' })).toBeDisabled();

      finish(problem(500, 'INTERNAL_ERROR'));
      expect(await screen.findByRole('button', { name: 'Save Recipe' })).toBeEnabled();
    });

    it('keeps every edit and the photo, and shows a photo error at the picker and in the summary', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(ready()));
      mockedMultipart.mockResolvedValue(
        problem(400, 'PHOTO_INVALID_IMAGE', { detail: PHOTO_MESSAGES.PHOTO_INVALID_IMAGE }),
      );
      show();
      await user.type(await screen.findByLabelText('Servings'), 'Two');
      await choosePhoto();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      const summary = await screen.findByRole('heading', { name: 'Please check the following' });
      expect(
        within(summary.parentElement as HTMLElement).getByRole('link', {
          name: PHOTO_MESSAGES.PHOTO_INVALID_IMAGE,
        }),
      ).toHaveAttribute('href', '#photo');
      expect(
        within(screen.getByRole('group', { name: 'Finished-dish photo (optional)' })).getByRole(
          'alert',
        ),
      ).toHaveTextContent(PHOTO_MESSAGES.PHOTO_INVALID_IMAGE);
      expect(screen.getByLabelText('Servings')).toHaveValue('Two');
      expect(screen.getByRole('img', { name: 'Preview of your photo' })).toBeInTheDocument();
    });

    it('keeps the edits and the photo on a network failure and lets Save be pressed again', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(ready()));
      mockedMultipart.mockResolvedValueOnce({ kind: 'unreachable' }).mockResolvedValueOnce(saved());
      show();
      await user.type(await screen.findByLabelText('Servings'), 'Two');
      const file = await choosePhoto();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(await screen.findByText(/can’t reach its server/)).toBeVisible();
      expect(screen.getByLabelText('Servings')).toHaveValue('Two');
      expect(screen.getByRole('img', { name: 'Preview of your photo' })).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(mockedMultipart).toHaveBeenCalledTimes(2);
      expect(mockedMultipart.mock.calls[1]?.[1].get('photo')).toBe(file);
      expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
    });

    it('shows a busy server as a form message, not a photo error, and lets Save be pressed again', async () => {
      const user = userEvent.setup();
      const busy = 'Too many photos are being processed right now. Try again in a moment.';
      mockedGet.mockResolvedValue(okResult(ready()));
      mockedMultipart
        .mockResolvedValueOnce(problem(503, 'PHOTO_PROCESSING_BUSY', { detail: busy }))
        .mockResolvedValueOnce(saved());
      show();
      await choosePhoto();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(await screen.findByText(busy)).toBeVisible();
      expect(
        within(screen.getByRole('group', { name: 'Finished-dish photo (optional)' })).getByRole(
          'alert',
        ),
      ).toBeEmptyDOMElement();
      expect(screen.getByRole('img', { name: 'Preview of your photo' })).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Save Recipe' }));

      expect(mockedMultipart).toHaveBeenCalledTimes(2);
      expect(await screen.findByTestId('location')).toHaveTextContent(`/submissions/${ID}`);
    });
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
