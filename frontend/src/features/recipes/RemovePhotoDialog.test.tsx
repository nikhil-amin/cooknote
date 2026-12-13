import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { deleteJson } from '../../api/client';
import { problem } from '../submissions/testData';
import { RemovePhotoDialog } from './RemovePhotoDialog';
import { RECIPE_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn() };
});

const mockedDelete = vi.mocked(deleteJson);
const onRemoved = vi.fn();

async function open() {
  const user = userEvent.setup();
  render(<RemovePhotoDialog recipeId={RECIPE_ID} disabled={false} onRemoved={onRemoved} />);
  await user.click(screen.getByRole('button', { name: 'Remove photo' }));
  return user;
}

describe('RemovePhotoDialog', () => {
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
    onRemoved.mockReset();
  });

  it('asks with the agreed wording and focuses Keep photo', async () => {
    await open();

    const dialog = screen.getByRole('dialog', { name: 'Remove this photo?' });
    expect(dialog).toHaveAccessibleDescription(
      'The photo will be deleted from this recipe everywhere it appears. This cannot be undone.',
    );
    expect(within(dialog).getByRole('button', { name: 'Keep photo' })).toHaveFocus();
    expect(within(dialog).getByRole('button', { name: 'Remove photo' })).toHaveClass(
      'button--danger',
    );
  });

  it('closes on Keep photo and returns focus to the Remove photo button', async () => {
    const user = await open();

    await user.click(screen.getByRole('button', { name: 'Keep photo' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove photo' })).toHaveFocus();
    expect(mockedDelete).not.toHaveBeenCalled();
  });

  it('closes on Escape and returns focus', async () => {
    const user = await open();

    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove photo' })).toHaveFocus();
  });

  // The native modal keeps focus inside in browsers (jsdom does not; e2e keyboard.spec.ts checks
  // it). Here: Shift+Tab from Keep photo reaches the dialog's own Remove photo.
  it('moves between its two buttons with the keyboard', async () => {
    const user = await open();
    const dialog = screen.getByRole('dialog');

    await user.tab({ shift: true });

    expect(within(dialog).getByRole('button', { name: 'Remove photo' })).toHaveFocus();
  });

  it('removes the photo on confirmation', async () => {
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    const user = await open();

    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove photo' }),
    );

    expect(mockedDelete).toHaveBeenCalledWith(`/api/v1/recipes/${RECIPE_ID}/photo`);
    expect(onRemoved).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('stays open with the reason when the removal fails', async () => {
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const user = await open();

    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove photo' }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(onRemoved).not.toHaveBeenCalled();
  });

  it('shows a not-found reason from the server', async () => {
    mockedDelete.mockResolvedValue(problem(404, 'RECIPE_NOT_FOUND'));
    const user = await open();

    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove photo' }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent('Detail of RECIPE_NOT_FOUND.');
  });
});
