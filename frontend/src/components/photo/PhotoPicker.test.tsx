import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { PhotoPicker } from './PhotoPicker';
import { PHOTO_MESSAGES } from './photoMessages';
import { photoFile } from './testData';

const createObjectURL = vi.fn((file: File) => `blob:${file.name}`);
const revokeObjectURL = vi.fn();

function Harness({ error, disabled }: { error?: string; disabled?: boolean }) {
  const [file, setFile] = useState<File | null>(null);
  return (
    <PhotoPicker id="photo" file={file} onChange={setFile} error={error} disabled={disabled} />
  );
}

function input(): HTMLInputElement {
  return screen.getByLabelText('Finished-dish photo (optional)', { selector: 'input' });
}

function choose(file: File) {
  fireEvent.change(input(), { target: { files: [file] } });
}

describe('PhotoPicker', () => {
  beforeEach(() => {
    vi.stubGlobal('URL', Object.assign(URL, { createObjectURL, revokeObjectURL }));
  });

  afterEach(() => {
    createObjectURL.mockClear();
    revokeObjectURL.mockClear();
    vi.unstubAllGlobals();
  });

  it('has a label, a hint linked to its controls and a Choose photo button', () => {
    render(<Harness />);

    expect(
      screen.getByRole('group', { name: 'Finished-dish photo (optional)' }),
    ).toBeInTheDocument();
    const button = screen.getByRole('button', { name: 'Choose photo' });
    expect(button).toHaveAccessibleDescription('JPEG, PNG or WebP, up to 5 MB.');
    expect(input()).toHaveAttribute('accept', 'image/jpeg,image/png,image/webp');
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });

  it('opens the file chooser from the button', async () => {
    const user = userEvent.setup();
    render(<Harness />);
    const click = vi.spyOn(input(), 'click');

    await user.click(screen.getByRole('button', { name: 'Choose photo' }));

    expect(click).toHaveBeenCalled();
  });

  it('refuses a file of another type in the browser and attaches nothing', () => {
    render(<Harness />);

    choose(photoFile('notes.pdf', 'application/pdf'));

    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_UNSUPPORTED_TYPE);
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Choose photo' })).toBeInTheDocument();
  });

  it('refuses a file over 5 MB in the browser and attaches nothing', () => {
    render(<Harness />);

    choose(photoFile('big.jpg', 'image/jpeg', 5 * 1024 * 1024 + 1));

    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_TOO_LARGE);
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });

  it('shows a preview, the size and the actions for an attached file', async () => {
    const user = userEvent.setup();
    render(<Harness />);

    choose(photoFile('dish.jpg', 'image/jpeg', 2.5 * 1024 * 1024));

    expect(screen.getByRole('img', { name: 'Preview of your photo' })).toHaveAttribute(
      'src',
      'blob:dish.jpg',
    );
    expect(screen.getByText('2.5 MB')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Choose a different photo' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Remove photo' }));

    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Choose photo' })).toBeInTheDocument();
  });

  it('revokes the preview address when the file changes and on unmount', () => {
    const { unmount } = render(<Harness />);

    choose(photoFile('first.jpg'));
    choose(photoFile('second.png', 'image/png'));

    expect(revokeObjectURL).toHaveBeenCalledWith('blob:first.jpg');
    expect(screen.getByRole('img')).toHaveAttribute('src', 'blob:second.png');

    unmount();

    expect(revokeObjectURL).toHaveBeenCalledWith('blob:second.png');
  });

  it('announces a server error passed in', () => {
    render(<Harness error={PHOTO_MESSAGES.PHOTO_INVALID_IMAGE} />);

    expect(screen.getByRole('alert')).toHaveTextContent(PHOTO_MESSAGES.PHOTO_INVALID_IMAGE);
    expect(screen.getByRole('button', { name: 'Choose photo' })).toHaveAccessibleDescription(
      `JPEG, PNG or WebP, up to 5 MB. ${PHOTO_MESSAGES.PHOTO_INVALID_IMAGE}`,
    );
  });

  it('disables its controls', () => {
    render(<Harness disabled />);

    expect(screen.getByRole('button', { name: 'Choose photo' })).toBeDisabled();
    expect(input()).toBeDisabled();
  });
});
