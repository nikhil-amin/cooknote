import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { RetryCountdown } from './RetryCountdown';

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

describe('RetryCountdown', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('counts down each second and announces only the start and the end', async () => {
    const onElapsed = vi.fn();
    render(<RetryCountdown seconds={3} onElapsed={onElapsed} />);

    const live = screen.getByRole('status');
    expect(screen.getByText('You can retry in 3 s')).toBeVisible();
    expect(live).toHaveTextContent('You can retry in 3 seconds.');

    await advance(1_000);
    expect(screen.getByText('You can retry in 2 s')).toBeVisible();
    expect(live).toHaveTextContent('You can retry in 3 seconds.');

    await advance(1_000);
    await advance(1_000);
    expect(screen.queryByText(/^You can retry in \d+ s$/)).not.toBeInTheDocument();
    expect(live).toHaveTextContent('You can retry now.');
    expect(onElapsed).toHaveBeenCalledTimes(1);

    await advance(10_000);
    expect(onElapsed).toHaveBeenCalledTimes(1);
  });

  it('shows and announces nothing when retrying is already allowed', () => {
    const onElapsed = vi.fn();
    render(<RetryCountdown seconds={0} onElapsed={onElapsed} />);

    expect(screen.getByRole('status')).toBeEmptyDOMElement();
    expect(onElapsed).not.toHaveBeenCalled();
  });

  it('starts again with a new key', async () => {
    const { rerender } = render(<RetryCountdown key="a" seconds={1} onElapsed={vi.fn()} />);
    await advance(1_000);
    rerender(<RetryCountdown key="b" seconds={5} onElapsed={vi.fn()} />);

    expect(screen.getByText('You can retry in 5 s')).toBeVisible();
    expect(screen.getByRole('status')).toHaveTextContent('You can retry in 5 seconds.');
  });

  // 012: a daily limit is hours away; the page names the time, so no seconds are shown.
  it('can count down without showing the seconds', () => {
    const onElapsed = vi.fn();
    render(<RetryCountdown seconds={2} onElapsed={onElapsed} quiet />);

    expect(screen.queryByText(/You can retry in/)).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toBeEmptyDOMElement();
    act(() => {
      vi.advanceTimersByTime(1_000);
    });
    act(() => {
      vi.advanceTimersByTime(1_000);
    });

    expect(onElapsed).toHaveBeenCalledTimes(1);
    expect(screen.getByRole('status')).toHaveTextContent('You can retry now.');
  });
});
