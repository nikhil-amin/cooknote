import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ShareRecipe } from './ShareRecipe';
import { RECIPE_ID } from './testData';

const LINK = `${window.location.origin}/recipes/${RECIPE_ID}`;

function show({
  writeText = vi.fn().mockResolvedValue(undefined),
  share,
}: { writeText?: () => Promise<void>; share?: () => Promise<void> } = {}) {
  const user = userEvent.setup();
  // After setup, which installs a clipboard of its own.
  Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
  if (share !== undefined) {
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });
  }
  render(<ShareRecipe recipeId={RECIPE_ID} name="Dal" />);
  return user;
}

const copy = () => screen.getByRole('button', { name: 'Copy link' });

describe('ShareRecipe', () => {
  afterEach(() => {
    Reflect.deleteProperty(navigator, 'share');
  });

  it('copies the recipe link and says so', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    const user = show({ writeText });

    await user.click(copy());

    expect(writeText).toHaveBeenCalledWith(LINK);
    expect(await screen.findByText('Link copied.')).toHaveAttribute('role', 'status');
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('shows the link, selected, when copying fails', async () => {
    const user = show({ writeText: vi.fn().mockRejectedValue(new Error('denied')) });

    await user.click(copy());

    const field = await screen.findByRole<HTMLInputElement>('textbox', { name: 'Recipe link' });
    expect(field).toHaveValue(LINK);
    expect(field).toHaveAttribute('readonly');
    expect(field).toHaveFocus();
    expect(field.selectionStart).toBe(0);
    expect(field.selectionEnd).toBe(LINK.length);
    expect(field).toHaveAccessibleDescription('Copy the link above.');
  });

  it('offers no share sheet when the browser has none', () => {
    show();

    expect(copy()).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Share…' })).not.toBeInTheDocument();
  });

  it('opens the share sheet where there is one, and still offers Copy link', async () => {
    const share = vi.fn().mockResolvedValue(undefined);
    const writeText = vi.fn().mockResolvedValue(undefined);
    const user = show({ share, writeText });

    await user.click(screen.getByRole('button', { name: 'Share…' }));
    await user.click(copy());

    expect(share).toHaveBeenCalledWith({ title: 'Dal', url: LINK });
    expect(writeText).toHaveBeenCalledWith(LINK);
  });

  it('shows nothing when the share sheet is cancelled', async () => {
    const share = vi.fn().mockRejectedValue(new DOMException('cancelled', 'AbortError'));
    const user = show({ share });

    await user.click(screen.getByRole('button', { name: 'Share…' }));

    expect(screen.getByRole('status')).toBeEmptyDOMElement();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  });
});
