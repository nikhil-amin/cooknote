import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { RecipeBody } from './RecipeBody';
import { recipe } from './testData';

/** A stand-in for the browser's speech synthesis that records what it was asked to say. */
class FakeUtterance {
  onstart: (() => void) | null = null;
  onend: (() => void) | null = null;
  onerror: (() => void) | null = null;
  constructor(readonly text: string) {}
}

function fakeSpeech() {
  const queue: FakeUtterance[] = [];
  const speech = {
    speak: vi.fn((utterance: FakeUtterance) => {
      queue.push(utterance);
    }),
    cancel: vi.fn(() => {
      queue.length = 0;
    }),
  };
  vi.stubGlobal('speechSynthesis', speech);
  vi.stubGlobal('SpeechSynthesisUtterance', FakeUtterance);
  return { speech, queue };
}

function show() {
  const content = recipe();
  render(<RecipeBody recipe={content} />);
  return content;
}

describe('RecipeBody kitchen helpers', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('lets the cook tick off ingredients and counts them', async () => {
    const user = userEvent.setup();
    const content = show();
    const total = content.ingredients.length;
    const boxes = within(screen.getByRole('list', { name: 'Ingredients' })).getAllByRole(
      'checkbox',
    );

    expect(boxes).toHaveLength(total);
    expect(screen.getByText(`0 of ${String(total)} ready`)).toHaveAttribute('aria-live', 'polite');

    await user.click(boxes[0] as HTMLElement);
    expect(boxes[0]).toBeChecked();
    expect(screen.getByText(`1 of ${String(total)} ready`)).toBeVisible();

    for (const box of boxes.slice(1)) {
      await user.click(box);
    }
    expect(screen.getByText(`All ${String(total)} ready. Time to cook.`)).toBeVisible();

    await user.click(boxes[0] as HTMLElement);
    expect(boxes[0]).not.toBeChecked();
  });

  it('names each checkbox with its ingredient', () => {
    show();

    expect(screen.getByRole('checkbox', { name: '200 g paneer' })).toBeInTheDocument();
  });

  it('offers no Read aloud where the browser cannot speak', () => {
    show();

    expect(screen.queryByRole('button', { name: 'Read aloud' })).not.toBeInTheDocument();
  });

  it('reads the steps aloud in order and marks the one being read', async () => {
    const { speech, queue } = fakeSpeech();
    const user = userEvent.setup();
    const content = show();

    await user.click(screen.getByRole('button', { name: 'Read aloud' }));

    expect(speech.speak).toHaveBeenCalledTimes(content.steps.length);
    expect(queue.map((utterance) => utterance.text)).toEqual(
      content.steps.map((step, index) => `Step ${String(index + 1)}. ${step}`),
    );
    expect(screen.getByRole('button', { name: 'Stop reading' })).toBeVisible();

    act(() => {
      queue[1]?.onstart?.();
    });
    const items = within(screen.getByRole('list', { name: 'Steps' })).getAllByRole('listitem');
    expect(items[1]).toHaveAttribute('aria-current', 'step');
    expect(items[0]).not.toHaveAttribute('aria-current');

    act(() => {
      queue.at(-1)?.onend?.();
    });
    expect(screen.getByRole('button', { name: 'Read aloud' })).toBeVisible();
    expect(items[1]).not.toHaveAttribute('aria-current');
  });

  it('stops reading on Stop and when the page goes away', async () => {
    const { speech } = fakeSpeech();
    const user = userEvent.setup();
    const content = recipe();
    const { unmount } = render(<RecipeBody recipe={content} />);

    await user.click(screen.getByRole('button', { name: 'Read aloud' }));
    await user.click(screen.getByRole('button', { name: 'Stop reading' }));
    expect(screen.getByRole('button', { name: 'Read aloud' })).toBeVisible();

    const cancels = speech.cancel.mock.calls.length;
    unmount();
    expect(speech.cancel.mock.calls.length).toBe(cancels + 1);
  });
});
