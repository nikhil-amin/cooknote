import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { isSlow, onSlowChange, SLOW_AFTER_MS, trackRequest } from './slowRequests';

function pending<T>() {
  let resolve: (value: T) => void = () => undefined;
  let reject: (reason: unknown) => void = () => undefined;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

describe('slowRequests', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('a quick request never counts as slow', async () => {
    const listener = vi.fn();
    const off = onSlowChange(listener);

    await trackRequest(Promise.resolve('fast'));
    vi.advanceTimersByTime(SLOW_AFTER_MS * 2);

    expect(isSlow()).toBe(false);
    expect(listener).not.toHaveBeenCalled();
    off();
  });

  it('a request still waiting after three seconds is slow until it answers', async () => {
    const request = pending<string>();
    const tracked = trackRequest(request.promise);

    vi.advanceTimersByTime(SLOW_AFTER_MS - 1);
    expect(isSlow()).toBe(false);
    vi.advanceTimersByTime(1);
    expect(isSlow()).toBe(true);

    request.resolve('late');
    await expect(tracked).resolves.toBe('late');
    expect(isSlow()).toBe(false);
  });

  it('stays slow until every slow request has answered, failures included', async () => {
    const first = pending<string>();
    const second = pending<string>();
    const one = trackRequest(first.promise);
    const two = trackRequest(second.promise).catch(() => 'failed');
    vi.advanceTimersByTime(SLOW_AFTER_MS);

    first.resolve('done');
    await one;
    expect(isSlow()).toBe(true);

    second.reject(new Error('network'));
    await two;
    expect(isSlow()).toBe(false);
  });
});
