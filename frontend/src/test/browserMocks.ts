import { act } from '@testing-library/react';
import { vi } from 'vitest';

/** The observers created since the last `mockViewport`, newest last. */
const observers: FakeObserver[] = [];

class FakeObserver {
  disconnected = false;
  private readonly callback: IntersectionObserverCallback;

  constructor(callback: IntersectionObserverCallback) {
    this.callback = callback;
    observers.push(this);
  }

  observe() {}

  disconnect() {
    this.disconnected = true;
  }

  report(isIntersecting: boolean) {
    this.callback([{ isIntersecting } as IntersectionObserverEntry], this as never);
  }
}

/**
 * jsdom has no layout: this fakes the screen width for media queries and an
 * IntersectionObserver that tests trigger by hand. Undo with `vi.unstubAllGlobals()`.
 */
export function mockViewport({ narrow }: { narrow: boolean }) {
  observers.length = 0;
  vi.stubGlobal('IntersectionObserver', FakeObserver);
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: narrow,
    media: query,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
  }));
}

/** Observers still watching. */
export const activeObservers = () => observers.filter((observer) => !observer.disconnected);

/** The watched element scrolls into (or out of) view. */
export function scrollIntoView(isIntersecting = true) {
  act(() => {
    activeObservers().forEach((observer) => {
      observer.report(isIntersecting);
    });
  });
}
