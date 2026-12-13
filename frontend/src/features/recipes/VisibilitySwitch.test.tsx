import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { putJson } from '../../api/client';
import { okResult } from '../submissions/testData';
import type { RecipeVisibility } from './recipesApi';
import { VisibilitySwitch } from './VisibilitySwitch';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, putJson: vi.fn() };
});

const mockedPut = vi.mocked(putJson);

function Switch({ initial }: { initial: RecipeVisibility }) {
  const [visibility, setVisibility] = useState(initial);
  return (
    <VisibilitySwitch recipeId="a" name="Dal" visibility={visibility} onChange={setVisibility} />
  );
}

const changed = (visibility: RecipeVisibility) => okResult({ visibility, publishedAt: null });

/** The button is named by the state it shows, then the recipe. */
const toggle = () => screen.getByRole('button', { name: /^(Public|Private): Dal$/ });

describe('VisibilitySwitch', () => {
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

  it('publishes at once and keeps focus', async () => {
    mockedPut.mockResolvedValue(changed('PUBLIC'));
    const user = userEvent.setup();
    render(<Switch initial="PRIVATE" />);

    expect(toggle()).toHaveAccessibleName('Private: Dal');
    expect(toggle()).toHaveTextContent('Private');
    await user.click(toggle());

    expect(mockedPut).toHaveBeenCalledWith('/api/v1/recipes/a/visibility', {
      visibility: 'PUBLIC',
    });
    expect(toggle()).toHaveAccessibleName('Public: Dal');
    expect(toggle()).toHaveTextContent('Public');
    expect(toggle()).toHaveFocus();
  });

  it('asks before making a recipe private', async () => {
    mockedPut.mockResolvedValue(changed('PRIVATE'));
    const user = userEvent.setup();
    render(<Switch initial="PUBLIC" />);

    await user.click(toggle());

    const dialog = screen.getByRole('dialog');
    expect(mockedPut).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: /make private/i }));

    expect(mockedPut).toHaveBeenCalledWith('/api/v1/recipes/a/visibility', {
      visibility: 'PRIVATE',
    });
    expect(dialog).not.toBeVisible();
    expect(toggle()).toHaveAccessibleName('Private: Dal');
  });

  it('stays public when the confirmation is cancelled', async () => {
    const user = userEvent.setup();
    render(<Switch initial="PUBLIC" />);

    await user.click(toggle());
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(mockedPut).not.toHaveBeenCalled();
    expect(toggle()).toHaveAccessibleName('Public: Dal');
  });

  it('keeps the old state and explains a failure', async () => {
    mockedPut.mockResolvedValue({ kind: 'unreachable' });
    const user = userEvent.setup();
    render(<Switch initial="PRIVATE" />);

    await user.click(toggle());

    expect(await screen.findByRole('alert')).toHaveTextContent(/can’t reach its server/);
    expect(toggle()).toHaveAccessibleName('Private: Dal');
  });
});
