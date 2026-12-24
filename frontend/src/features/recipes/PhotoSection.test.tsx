import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { type ApiResult, deleteJson, getJson, putMultipart } from '../../api/client';
import { PHOTO_MESSAGES } from '../../components/photo/photoMessages';
import { photo, photoFile } from '../../components/photo/testData';
import type { RecipePhoto } from '../../components/photo/types';
import { okResult, problem } from '../submissions/testData';
import { PhotoSection } from './PhotoSection';
import { RECIPE_ID, recipe } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, deleteJson: vi.fn(), getJson: vi.fn(), putMultipart: vi.fn() };
});

const mockedPut = vi.mocked(putMultipart);
const mockedDelete = vi.mocked(deleteJson);
const mockedGet = vi.mocked(getJson);
const onChange = vi.fn();

const UPLOAD_FAILED = 'Your photo could not be uploaded. Check your connection and try again.';

function show(current: RecipePhoto | null = null) {
  return render(
    <PhotoSection recipe={{ id: RECIPE_ID, name: 'Dal', photo: current }} onChange={onChange} />,
  );
}

function choose(file: File) {
  const label = screen.getByRole('button', { name: /^(Add|Replace) photo$/ }).textContent;
  fireEvent.change(screen.getByLabelText(label, { selector: 'input' }), {
    target: { files: [file] },
  });
}

describe('PhotoSection', () => {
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
    mockedDelete.mockReset();
    mockedGet.mockReset();
    onChange.mockReset();
  });

  it('without a photo: placeholder, Add photo and the format hint', () => {
    show();

    expect(screen.getByTestId('photo-placeholder')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add photo' })).toHaveAccessibleDescription(
      'JPEG, PNG or WebP, up to 5 MB.',
    );
    expect(screen.queryByRole('button', { name: 'Remove photo' })).not.toBeInTheDocument();
  });

  it('with a photo: the image, Replace photo and Remove photo', () => {
    show(photo());

    expect(screen.getByRole('img', { name: 'Photo of Dal' })).toHaveAttribute(
      'src',
      photo().displayUrl,
    );
    expect(screen.getByRole('button', { name: 'Replace photo' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Remove photo' })).toBeInTheDocument();
  });

  it('uploads a chosen file at once, announcing it and disabling the actions', async () => {
    let finish: (value: ApiResult<never>) => void = () => undefined;
    mockedPut.mockReturnValue(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    show(photo());
    const file = photoFile('new.png', 'image/png');

    choose(file);

    // A photo this small is sent as it is, once the size check has run.
    await vi.waitFor(() => {
      expect(mockedPut.mock.calls[0]?.[1].get('photo')).toBe(file);
    });
    expect(screen.getByRole('status')).toHaveTextContent('Uploading photo…');
    expect(screen.getByRole('button', { name: 'Replace photo' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Remove photo' })).toBeDisabled();

    const change = { photo: photo({ width: 800 }), updatedAt: '2026-12-12T10:00:00Z' };
    finish(okResult(change) as never);

    await vi.waitFor(() => {
      expect(onChange).toHaveBeenCalledWith(change);
    });
    expect(screen.getByRole('status')).toHaveTextContent('');
  });

  it('shows a rejection and leaves the current photo', async () => {
    mockedPut.mockResolvedValue(
      problem(400, 'PHOTO_INVALID_IMAGE', { detail: PHOTO_MESSAGES.PHOTO_INVALID_IMAGE }),
    );
    show(photo());

    choose(photoFile());

    expect(await screen.findByText(PHOTO_MESSAGES.PHOTO_INVALID_IMAGE)).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_INVALID_IMAGE);
    expect(screen.getByRole('img', { name: 'Photo of Dal' })).toBeInTheDocument();
    expect(onChange).not.toHaveBeenCalled();
  });

  it('refuses a wrong type or size in the browser without uploading', () => {
    show();

    choose(photoFile('notes.pdf', 'application/pdf'));
    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_UNSUPPORTED_TYPE);

    choose(photoFile('big.jpg', 'image/jpeg', 6 * 1024 * 1024));
    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_TOO_LARGE);

    expect(mockedPut).not.toHaveBeenCalled();
  });

  it('offers Try again after a network failure, resending the same file', async () => {
    const user = userEvent.setup();
    const change = { photo: photo(), updatedAt: '2026-12-12T10:00:00Z' };
    mockedPut
      .mockResolvedValueOnce({ kind: 'unreachable' })
      .mockResolvedValueOnce(okResult(change));
    show();
    const file = photoFile('dish.jpg');

    choose(file);

    expect(await screen.findByText(UPLOAD_FAILED)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(mockedPut).toHaveBeenCalledTimes(2);
    expect(mockedPut.mock.calls[1]?.[1].get('photo')).toBe(file);
    await vi.waitFor(() => {
      expect(onChange).toHaveBeenCalledWith(change);
    });
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
  });

  it('offers Try again with the server message when the server is too busy', async () => {
    const user = userEvent.setup();
    const busy = 'Too many photos are being processed right now. Try again in a moment.';
    const change = { photo: photo(), updatedAt: '2026-12-12T10:00:00Z' };
    mockedPut
      .mockResolvedValueOnce(problem(503, 'PHOTO_PROCESSING_BUSY', { detail: busy }))
      .mockResolvedValueOnce(okResult(change));
    show();
    const file = photoFile('dish.jpg');

    choose(file);

    expect(await screen.findByText(busy)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(mockedPut.mock.calls[1]?.[1].get('photo')).toBe(file);
    await vi.waitFor(() => {
      expect(onChange).toHaveBeenCalledWith(change);
    });
  });

  it('removes the photo after confirmation, announces it and reports the new state', async () => {
    const user = userEvent.setup();
    mockedDelete.mockResolvedValue({ kind: 'response', ok: true, status: 204, body: null });
    mockedGet.mockResolvedValue(
      okResult(recipe({ photo: null, updatedAt: '2026-12-12T11:00:00Z' })),
    );
    const { rerender } = show(photo());

    await user.click(screen.getByRole('button', { name: 'Remove photo' }));
    await user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: 'Remove photo' }),
    );

    expect(onChange).toHaveBeenCalledWith({ photo: null });
    await vi.waitFor(() => {
      expect(onChange).toHaveBeenCalledWith({ photo: null, updatedAt: '2026-12-12T11:00:00Z' });
    });
    rerender(
      <PhotoSection recipe={{ id: RECIPE_ID, name: 'Dal', photo: null }} onChange={onChange} />,
    );

    expect(screen.getByRole('status')).toHaveTextContent('Photo removed.');
    expect(screen.getByTestId('photo-placeholder')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add photo' })).toHaveFocus();
  });
});
