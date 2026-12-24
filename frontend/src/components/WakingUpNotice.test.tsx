import { act, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { SLOW_AFTER_MS, trackRequest } from '../api/slowRequests';
import { WakingUpNotice } from './WakingUpNotice';

describe('WakingUpNotice', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('says the site is waking up while a request is slow, then goes away', async () => {
    let answer: (value: string) => void = () => undefined;
    render(<WakingUpNotice />);
    const tracked = trackRequest(
      new Promise<string>((resolve) => {
        answer = resolve;
      }),
    );

    expect(screen.getByRole('status')).toHaveTextContent('');
    act(() => {
      vi.advanceTimersByTime(SLOW_AFTER_MS);
    });
    expect(screen.getByRole('status')).toHaveTextContent('CookNote is waking up');

    await act(async () => {
      answer('ok');
      await tracked;
    });
    expect(screen.getByRole('status')).toHaveTextContent('');
  });
});
