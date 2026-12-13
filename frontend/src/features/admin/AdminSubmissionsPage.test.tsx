import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, getJson } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { AdminSubmissionsPage } from './AdminSubmissionsPage';
import { summary } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const page = (items: unknown[], nextCursor: string | null = null): ApiResult<never> =>
  ({
    kind: 'response',
    ok: true,
    status: 200,
    body: { items, nextCursor },
  }) as unknown as ApiResult<never>;

function show(url = '/admin/submissions?status=FAILED') {
  renderRoute(<AdminSubmissionsPage />, {
    path: '/admin/submissions',
    url,
    auth: makeAuth({ username: 'kitchen_ops', role: 'ADMIN' }),
  });
}

const statusLinks = () =>
  within(screen.getByRole('navigation', { name: 'Submission status' })).getAllByRole('link');

describe('AdminSubmissionsPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('offers the four statuses, never Saved, and marks the chosen one', async () => {
    mockedGet.mockResolvedValue(page([]));

    show('/admin/submissions?status=PROCESSING');

    expect(statusLinks().map((link) => link.textContent)).toEqual([
      'Waiting',
      'In progress',
      'Failed',
      'Ready for review',
    ]);
    expect(statusLinks()[1]).toHaveAttribute('aria-current', 'page');
    expect(screen.queryByRole('link', { name: /saved/i })).not.toBeInTheDocument();
    expect(await screen.findByText('No submissions are being analysed right now.')).toBeVisible();
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/admin/submissions?status=PROCESSING');
  });

  it.each(['/admin/submissions', '/admin/submissions?status=SAVED'])(
    'shows the failed list at %s',
    async (url) => {
      mockedGet.mockResolvedValue(page([]));

      show(url);

      expect(await screen.findByText('No failed submissions right now.')).toBeVisible();
      expect(mockedGet).toHaveBeenCalledWith('/api/v1/admin/submissions?status=FAILED');
      expect(statusLinks()[2]).toHaveAttribute('aria-current', 'page');
    },
  );

  it('lists submissions in a captioned table that links to their details', async () => {
    mockedGet.mockResolvedValue(page([summary()]));

    show();

    const table = await screen.findByRole('table', { name: 'Failed submissions' });
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((header) => header.textContent),
    ).toEqual(['Submitted text', 'Owner', 'Submitted', 'Last change', 'Attempts']);
    expect(within(table).getByRole('link', { name: 'I take two onions…' })).toHaveAttribute(
      'href',
      '/admin/submissions/6f1c2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c',
    );
    expect(within(table).getByRole('cell', { name: 'priya_cooks' })).toBeInTheDocument();
    expect(within(table).getByRole('cell', { name: '3' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });

  it('appends the next page and moves focus to its first row', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce(page([summary({ textPreview: 'First' })], 'next'))
      .mockResolvedValue(
        page([summary({ id: '00000000-0000-0000-0000-000000000002', textPreview: 'Second' })]),
      );
    show();

    await user.click(await screen.findByRole('button', { name: 'Load more' }));

    expect(mockedGet).toHaveBeenLastCalledWith(
      '/api/v1/admin/submissions?status=FAILED&cursor=next',
    );
    await waitFor(() => {
      expect(screen.getByRole('link', { name: 'Second' })).toHaveFocus();
    });
    expect(screen.getByRole('link', { name: 'First' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });

  it('offers Try again when the list cannot be loaded', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce({ kind: 'unreachable' }).mockResolvedValue(page([summary()]));
    show();

    await user.click(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('table')).toBeInTheDocument();
  });

  it('keeps the rows and offers Load more again when a further page fails', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce(page([summary()], 'next'))
      .mockResolvedValue({ kind: 'unreachable' });
    show();

    await user.click(await screen.findByRole('button', { name: 'Load more' }));

    expect(await screen.findByText(/can’t reach its server/)).toBeInTheDocument();
    expect(screen.getByRole('table')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Load more' })).toBeEnabled();
  });
});
