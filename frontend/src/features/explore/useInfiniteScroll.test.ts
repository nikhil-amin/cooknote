import { act, renderHook } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { activeObservers, mockViewport, scrollIntoView } from '../../test/browserMocks';
import { useInfiniteScroll } from './useInfiniteScroll';

function watch({ narrow, active = true }: { narrow: boolean; active?: boolean }) {
  mockViewport({ narrow });
  const onReach = vi.fn();
  const hook = renderHook(({ on }) => useInfiniteScroll(onReach, on), {
    initialProps: { on: active },
  });
  act(() => {
    hook.result.current(document.createElement('div'));
  });
  return { onReach, hook };
}

describe('useInfiniteScroll', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('calls when the sentinel comes into view on a phone-width screen', () => {
    const { onReach } = watch({ narrow: true });

    scrollIntoView(false);
    expect(onReach).not.toHaveBeenCalled();
    scrollIntoView();

    expect(onReach).toHaveBeenCalledTimes(1);
  });

  it('never watches on a wider screen', () => {
    const { onReach } = watch({ narrow: false });

    scrollIntoView();

    expect(activeObservers()).toHaveLength(0);
    expect(onReach).not.toHaveBeenCalled();
  });

  it('stops watching while a load is in flight, and resumes after', () => {
    const { onReach, hook } = watch({ narrow: true });

    hook.rerender({ on: false });
    scrollIntoView();
    expect(onReach).not.toHaveBeenCalled();

    hook.rerender({ on: true });
    scrollIntoView();
    expect(onReach).toHaveBeenCalledTimes(1);
  });

  it('stops watching when unmounted', () => {
    const { hook } = watch({ narrow: true });
    expect(activeObservers()).toHaveLength(1);

    hook.unmount();

    expect(activeObservers()).toHaveLength(0);
  });
});
