import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { nextDelay, usePolling } from './usePolling';

function setHidden(hidden: boolean) {
  Object.defineProperty(document, 'hidden', { configurable: true, get: () => hidden });
  document.dispatchEvent(new Event('visibilitychange'));
}

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

describe('usePolling', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    setHidden(false);
    vi.useRealTimers();
  });

  it('backs off 1 s × 1.5 up to 10 s', () => {
    const delays = [1_000];
    for (let index = 0; index < 8; index++) {
      delays.push(nextDelay(delays.at(-1) ?? 0));
    }
    expect(delays).toEqual([1_000, 1_500, 2_250, 3_375, 5_062.5, 7_593.75, 10_000, 10_000, 10_000]);
  });

  it('can be capped at a shorter wait', () => {
    expect(nextDelay(4_000, 5_000)).toBe(5_000);
    expect(nextDelay(5_000, 5_000)).toBe(5_000);
  });

  it('polls at growing intervals while active', async () => {
    const poll = vi.fn().mockResolvedValue(undefined);
    renderHook(() => {
      usePolling(poll, true);
    });

    await advance(999);
    expect(poll).toHaveBeenCalledTimes(0);
    await advance(1);
    expect(poll).toHaveBeenCalledTimes(1);
    await advance(1_499);
    expect(poll).toHaveBeenCalledTimes(1);
    await advance(1);
    expect(poll).toHaveBeenCalledTimes(2);
    await advance(2_250);
    expect(poll).toHaveBeenCalledTimes(3);
  });

  it('stops when the caller says the status is final', async () => {
    const poll = vi.fn().mockResolvedValue(undefined);
    const { rerender } = renderHook(
      ({ active }: { active: boolean }) => {
        usePolling(poll, active);
      },
      { initialProps: { active: true } },
    );

    await advance(1_000);
    expect(poll).toHaveBeenCalledTimes(1);
    rerender({ active: false });
    await advance(60_000);
    expect(poll).toHaveBeenCalledTimes(1);
  });

  it('pauses while the tab is hidden', async () => {
    const poll = vi.fn().mockResolvedValue(undefined);
    renderHook(() => {
      usePolling(poll, true);
    });

    setHidden(true);
    await advance(30_000);
    expect(poll).not.toHaveBeenCalled();

    setHidden(false);
    await advance(1_000);
    expect(poll).toHaveBeenCalledTimes(1);
  });

  it('never polls after unmount', async () => {
    const poll = vi.fn().mockResolvedValue(undefined);
    const { unmount } = renderHook(() => {
      usePolling(poll, true);
    });

    unmount();
    await advance(60_000);
    expect(poll).not.toHaveBeenCalled();
  });

  it('starts again from 1 s when the restart key changes', async () => {
    const poll = vi.fn().mockResolvedValue(undefined);
    const { rerender } = renderHook(
      ({ key }: { key: number }) => {
        usePolling(poll, true, key);
      },
      { initialProps: { key: 0 } },
    );

    await advance(1_000 + 1_500 + 2_250);
    expect(poll).toHaveBeenCalledTimes(3);
    rerender({ key: 1 });
    await advance(1_000);
    expect(poll).toHaveBeenCalledTimes(4);
  });
});
