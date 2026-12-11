import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { putJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { okResult, problem } from '../submissions/testData';
import { MakePrivateDialog } from './MakePrivateDialog';
import { RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, putJson: vi.fn() };
});

const mockedPut = vi.mocked(putJson);

const WARNING =
  'Making this recipe private will remove it from the Saved collections of everyone who ' +
  'bookmarked it.';
const ALSO =
  'It will also disappear from Explore, and its link will stop working for everyone but you.';
const PRIVATE = { id: RECIPE_ID, visibility: 'PRIVATE', publishedAt: null };

async function open() {
  const user = userEvent.setup();
  const onMadePrivate = vi.fn();
  renderRoute(<MakePrivateDialog recipeId={RECIPE_ID} onMadePrivate={onMadePrivate} />, {
    path: '/recipes/:id',
    url: `/recipes/${RECIPE_ID}`,
  });
  await user.click(screen.getByRole('button', { name: 'Make private' }));
  return { user, onMadePrivate };
}

const confirm = () =>
  within(screen.getByRole('dialog')).getByRole('button', { name: 'Make private' });

describe('MakePrivateDialog', () => {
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
    mockedPut.mockReset();
  });

  it('asks with the required wording and focuses Cancel', async () => {
    await open();

    const dialog = screen.getByRole('dialog', { name: 'Make this recipe private?' });
    expect(within(dialog).getByText(WARNING)).toBeVisible();
    expect(within(dialog).getByText(ALSO)).toBeVisible();
    expect(dialog).toHaveAccessibleDescription(`${WARNING} ${ALSO}`);
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus();
    expect(mockedPut).not.toHaveBeenCalled();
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
  ])('closes on %s, changes nothing and returns focus', async (_, dismiss) => {
    const { user, onMadePrivate } = await open();

    await dismiss(user);

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Make private' })).toHaveFocus();
    expect(mockedPut).not.toHaveBeenCalled();
    expect(onMadePrivate).not.toHaveBeenCalled();
  });

  it('is busy and disabled while the request runs', async () => {
    mockedPut.mockReturnValue(new Promise(() => undefined));
    const { user } = await open();

    await user.click(confirm());

    expect(screen.getByRole('button', { name: 'Making private…' })).toBeDisabled();
    expect(mockedPut).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}/visibility`, {
      visibility: 'PRIVATE',
    });
  });

  it('closes and reports success', async () => {
    mockedPut.mockResolvedValue(okResult(PRIVATE));
    const { user, onMadePrivate } = await open();

    await user.click(confirm());

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(onMadePrivate).toHaveBeenCalledWith({ visibility: 'PRIVATE', publishedAt: null });
  });

  it('says when the recipe no longer exists, with a way to My Recipes', async () => {
    mockedPut.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    const { user, onMadePrivate } = await open();

    await user.click(confirm());

    expect(await screen.findByRole('alert')).toHaveTextContent('This recipe no longer exists.');
    expect(screen.getByRole('link', { name: 'My Recipes' })).toHaveAttribute('href', '/');
    expect(onMadePrivate).not.toHaveBeenCalled();
  });

  it('stays open and explains an error', async () => {
    mockedPut.mockResolvedValue({ kind: 'unreachable' });
    const { user } = await open();

    await user.click(confirm());

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(screen.getByRole('dialog')).toBeVisible();
    expect(confirm()).toBeEnabled();
  });
});
