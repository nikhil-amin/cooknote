import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { deleteJson } from '../../api/client';
import { DELETE_ENTRY_WARNING, DeleteEntryDialog } from './DeleteEntryDialog';
import { ID, okResult, problem } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn() };
});

const mockedDelete = vi.mocked(deleteJson);

function show() {
  const onDeleted = vi.fn();
  const onRefused = vi.fn();
  render(<DeleteEntryDialog entryId={ID} onDeleted={onDeleted} onRefused={onRefused} />);
  return { onDeleted, onRefused };
}

const open = async (user: ReturnType<typeof userEvent.setup>) => {
  await user.click(screen.getByRole('button', { name: 'Delete' }));
  return screen.getByRole('dialog', { name: 'Delete this recipe?' });
};

/** The confirmation is the second Delete button: the first opens the dialog. */
const confirm = () => screen.getAllByRole('button', { name: 'Delete' })[1] as HTMLElement;

describe('DeleteEntryDialog', () => {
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

  it('warns first, starts on Cancel and returns focus on Escape without deleting', async () => {
    const user = userEvent.setup();
    show();

    const dialog = await open(user);

    expect(dialog).toHaveAccessibleDescription(DELETE_ENTRY_WARNING);
    expect(screen.getByRole('button', { name: 'Cancel' })).toHaveFocus();

    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Delete' })).toHaveFocus();
    expect(mockedDelete).not.toHaveBeenCalled();
  });

  it('changes nothing on Cancel', async () => {
    const user = userEvent.setup();
    const { onDeleted } = show();

    await open(user);
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(mockedDelete).not.toHaveBeenCalled();
    expect(onDeleted).not.toHaveBeenCalled();
  });

  it('deletes on confirmation', async () => {
    mockedDelete.mockResolvedValue(okResult(null, 204));
    const user = userEvent.setup();
    const { onDeleted } = show();

    await open(user);
    await user.click(confirm());

    expect(mockedDelete).toHaveBeenCalledWith(`/api/v1/submissions/${ID}`);
    expect(onDeleted).toHaveBeenCalledTimes(1);
  });

  it('stays open and explains when the server cannot be reached', async () => {
    mockedDelete.mockResolvedValue({ kind: 'unreachable' });
    const user = userEvent.setup();
    const { onDeleted } = show();

    await open(user);
    await user.click(confirm());

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(onDeleted).not.toHaveBeenCalled();
  });

  it('closes and hands back a refusal', async () => {
    mockedDelete.mockResolvedValue(problem(409, 'SUBMISSION_LOCKED'));
    const user = userEvent.setup();
    const { onRefused } = show();

    await open(user);
    await user.click(confirm());

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(onRefused).toHaveBeenCalledWith(expect.objectContaining({ code: 'SUBMISSION_LOCKED' }));
  });
});
