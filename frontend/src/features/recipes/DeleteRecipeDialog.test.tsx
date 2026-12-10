import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { deleteJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { okResult, problem } from '../submissions/testData';
import { DeleteRecipeDialog } from './DeleteRecipeDialog';
import { RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn() };
});

const mockedDelete = vi.mocked(deleteJson);

const WARNING =
  'This recipe will be permanently deleted. It will disappear from Explore, be removed from all ' +
  'Saved collections, and its photo will be deleted. This cannot be undone.';

function show() {
  return renderRoute(<DeleteRecipeDialog recipeId={RECIPE_ID} />, {
    path: '/recipes/:id',
    url: `/recipes/${RECIPE_ID}`,
  });
}

async function open() {
  const user = userEvent.setup();
  show();
  await user.click(screen.getByRole('button', { name: 'Delete' }));
  return user;
}

describe('DeleteRecipeDialog', () => {
  // jsdom has the element but not its modal methods.
  beforeAll(() => {
    HTMLDialogElement.prototype.showModal = function showModal(this: HTMLDialogElement) {
      this.open = true;
    };
    HTMLDialogElement.prototype.close = function close(this: HTMLDialogElement) {
      this.open = false;
      this.dispatchEvent(new Event('close'));
    };
  });

  afterEach(() => {
    mockedDelete.mockReset();
  });

  it('is closed until Delete is chosen', () => {
    show();

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('asks with the required wording and focuses Cancel', async () => {
    await open();

    const dialog = screen.getByRole('dialog', { name: 'Delete this recipe?' });
    expect(dialog).toHaveAccessibleDescription(WARNING);
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus();
    expect(mockedDelete).not.toHaveBeenCalled();
  });

  it.each([
    [
      'Cancel',
      async (user: ReturnType<typeof userEvent.setup>) => {
        await user.click(screen.getByRole('button', { name: 'Cancel' }));
      },
    ],
    [
      'Escape',
      async (user: ReturnType<typeof userEvent.setup>) => {
        await user.keyboard('{Escape}');
      },
    ],
  ])('closes on %s, deletes nothing and returns focus to Delete', async (_, dismiss) => {
    const user = await open();

    await dismiss(user);

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete' })).toHaveFocus();
    expect(mockedDelete).not.toHaveBeenCalled();
  });

  it('is busy and disabled while deleting', async () => {
    mockedDelete.mockReturnValue(new Promise(() => undefined));
    const user = await open();

    await user.click(screen.getByRole('button', { name: 'Delete recipe' }));

    expect(screen.getByRole('button', { name: 'Deleting…' })).toBeDisabled();
    expect(mockedDelete).toHaveBeenCalledTimes(1);
    expect(mockedDelete).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}`);
  });

  it.each([
    ['success', okResult(null, 204), 'Recipe deleted.'],
    [
      'an already deleted recipe',
      problem(404, 'RECIPE_NOT_FOUND'),
      'This recipe no longer exists.',
    ],
  ])('goes to My Recipes with a message after %s', async (_, result, flash) => {
    mockedDelete.mockResolvedValue(result);
    const user = await open();

    await user.click(screen.getByRole('button', { name: 'Delete recipe' }));

    const location = await screen.findByTestId('location');
    expect(location).toHaveTextContent(/^\/$/);
    expect(location).toHaveAttribute('data-state', JSON.stringify({ flash }));
  });

  it('stays open and explains an error', async () => {
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const user = await open();

    await user.click(screen.getByRole('button', { name: 'Delete recipe' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(screen.getByRole('dialog')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Delete recipe' })).toBeEnabled();
  });
});
