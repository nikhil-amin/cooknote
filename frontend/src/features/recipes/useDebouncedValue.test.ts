import { act, renderHook } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { useDebouncedValue } from './useDebouncedValue';

describe('useDebouncedValue', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  function advance(ms: number) {
    act(() => {
      vi.advanceTimersByTime(ms);
    });
  }

  function setup() {
    return renderHook(({ value }) => useDebouncedValue(value, 300), {
      initialProps: { value: 'a' },
    });
  }

  it('starts with the first value', () => {
    expect(setup().result.current).toBe('a');
  });

  it('follows only after 300 ms without a change', () => {
    const { result, rerender } = setup();

    rerender({ value: 'ab' });
    advance(299);
    rerender({ value: 'abc' });
    advance(299);
    expect(result.current).toBe('a');

    advance(1);
    expect(result.current).toBe('abc');
  });

  it('clears its timer on unmount', () => {
    const { rerender, unmount } = setup();
    rerender({ value: 'ab' });

    unmount();

    expect(vi.getTimerCount()).toBe(0);
  });
});
