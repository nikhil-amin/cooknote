import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import type { SubmissionPage, SubmissionSummary } from './submissionsApi';
import { relativeTime, SubmissionsPage } from './SubmissionsPage';
import { okResult } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

function item(id: string, status: SubmissionSummary['status']): SubmissionSummary {
  return { id, status, submittedAt: '2026-12-10T09:15:02Z', textPreview: `Preview of ${id}…` };
}

function page(items: SubmissionSummary[], hasMore = false, number = 0): SubmissionPage {
  return { items, page: number, size: 20, hasMore };
}

function show() {
  return renderRoute(<SubmissionsPage />, { path: '/submissions' });
}

describe('SubmissionsPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    vi.useRealTimers();
  });

  it('shows a card per submission with status text, icon, time and preview', async () => {
    mockedGet.mockResolvedValue(okResult(page([item('a', 'ANALYSIS_READY'), item('b', 'FAILED')])));
    show();

    const [first, second, ...rest] = await screen.findAllByRole('listitem');
    if (first === undefined || second === undefined) {
      throw new Error('expected two cards');
    }
    expect(rest).toHaveLength(0);
    expect(within(first).getByText('Draft ready')).toBeVisible();
    expect(within(first).getByRole('link', { name: 'Review draft' })).toHaveAttribute(
      'href',
      '/submissions/a',
    );
    expect(within(second).getByText('Analysis failed')).toBeVisible();
    expect(
      within(second).getByRole('link', { name: 'View submission' }),
    ).toHaveAccessibleDescription('Preview of b…');
    const time = first.querySelector('time');
    expect(time).toHaveAttribute('datetime', '2026-12-10T09:15:02Z');
    expect(time).toHaveAttribute('title');
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/submissions?page=0&size=20');
  });

  it('shows the empty state with a link to Add Recipe', async () => {
    mockedGet.mockResolvedValue(okResult(page([])));
    show();

    expect(
      await screen.findByText('No recipes waiting. Add a recipe to get started.'),
    ).toBeVisible();
    expect(screen.getByRole('link', { name: 'Add Recipe' })).toHaveAttribute(
      'href',
      '/recipes/new',
    );
  });

  it('loads more pages', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce(okResult(page([item('a', 'FAILED')], true)))
      .mockResolvedValueOnce(okResult(page([item('b', 'FAILED')], false, 1)));
    show();

    await user.click(await screen.findByRole('button', { name: 'Load more' }));

    expect(await screen.findAllByRole('listitem')).toHaveLength(2);
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/submissions?page=1&size=20');
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });

  it('polls while an item is being analysed and stops when none is', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    mockedGet
      .mockResolvedValueOnce(okResult(page([item('a', 'PROCESSING')])))
      .mockResolvedValueOnce(okResult(page([item('a', 'ANALYSIS_READY')])));
    show();

    expect(await screen.findByText('Analysing')).toBeVisible();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(1_000);
    });
    expect(screen.getByText('Draft ready')).toBeVisible();
    await act(async () => {
      await vi.advanceTimersByTimeAsync(60_000);
    });
    expect(mockedGet).toHaveBeenCalledTimes(2);
  });
});

describe('relativeTime', () => {
  const now = Date.parse('2026-12-10T10:00:00Z');
  it.each([
    ['2026-12-10T09:59:30Z', '30 seconds ago'],
    ['2026-12-10T09:58:00Z', '2 minutes ago'],
    ['2026-12-10T07:00:00Z', '3 hours ago'],
    ['2026-12-09T10:00:00Z', 'yesterday'],
  ])('describes %s as %s', (iso, text) => {
    expect(relativeTime(iso, now)).toBe(text);
  });
});
