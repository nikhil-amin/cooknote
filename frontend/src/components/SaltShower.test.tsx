import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SALT_SHOWER_MS, SaltShower } from './SaltShower';

/** Fakes the visitor's motion setting; jsdom has no matchMedia of its own. */
function prefersReducedMotion(reduce: boolean) {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: reduce && query === '(prefers-reduced-motion: reduce)',
    media: query,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
  }));
}

describe('SaltShower', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('draws the shaker, the salt and the stamp, hidden from assistive technology', () => {
    prefersReducedMotion(false);
    render(<SaltShower onDone={vi.fn()} />);

    const shower = screen.getByTestId('salt-shower');
    expect(shower).toHaveAttribute('aria-hidden', 'true');
    expect(shower.querySelectorAll('.salt-shower__grain').length).toBeGreaterThan(10);
    expect(shower).toHaveTextContent('Public');
  });

  it('says it is done once the moment has played', () => {
    prefersReducedMotion(false);
    const onDone = vi.fn();
    render(<SaltShower onDone={onDone} />);

    act(() => {
      vi.advanceTimersByTime(SALT_SHOWER_MS - 1);
    });
    expect(onDone).not.toHaveBeenCalled();
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(onDone).toHaveBeenCalledOnce();
  });

  it('draws nothing and finishes at once for visitors who prefer reduced motion', () => {
    prefersReducedMotion(true);
    const onDone = vi.fn();
    render(<SaltShower onDone={onDone} />);

    expect(screen.queryByTestId('salt-shower')).not.toBeInTheDocument();
    act(() => {
      vi.advanceTimersByTime(0);
    });
    expect(onDone).toHaveBeenCalledOnce();
  });

  it('stops its timer when it goes away early', () => {
    prefersReducedMotion(false);
    const onDone = vi.fn();
    const { unmount } = render(<SaltShower onDone={onDone} />);

    unmount();
    act(() => {
      vi.advanceTimersByTime(SALT_SHOWER_MS);
    });
    expect(onDone).not.toHaveBeenCalled();
  });
});
