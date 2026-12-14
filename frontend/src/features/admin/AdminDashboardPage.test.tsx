import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { okResult, problem } from '../submissions/testData';
import { AdminDashboardPage } from './AdminDashboardPage';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);

const FIGURES = {
  totalUsers: 128,
  totalRecipes: 945,
  pendingSubmissions: 3,
  failedSubmissions: 7,
  ai: {
    configured: true,
    monthSpendUsd: '1.24',
    monthBudgetUsd: '5.00',
    monthLiveAttempts: 37,
    budgetReached: false,
  },
};

const show = () => renderRoute(<AdminDashboardPage />, { path: '/admin' });

const figures = () =>
  screen.getAllByRole('term').map((term, index) => {
    const value = screen.getAllByRole('definition')[index];
    return [term.textContent, value?.firstChild?.textContent];
  });

describe('AdminDashboardPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
  });

  it('says it is loading, then lists the figures with their labels', async () => {
    mockedGet.mockResolvedValue(okResult(FIGURES));
    show();

    expect(screen.getByRole('status')).toHaveTextContent('Loading figures…');
    expect(screen.getByRole('heading', { level: 1, name: 'Dashboard' })).toBeInTheDocument();
    await screen.findByText('945');
    expect(figures()).toEqual([
      ['Total users', '128'],
      ['Total recipes', '945'],
      ['Pending submissions (waiting or in progress)', '3'],
      ['Failed submissions', '7'],
      ['AI usage this month', 'US$1.24 of US$5.00'],
    ]);
    expect(mockedGet).toHaveBeenCalledWith('/api/v1/admin/dashboard');
    expect(document.title).toContain('Admin dashboard');
  });

  it('links the pending and failed figures to their lists', async () => {
    mockedGet.mockResolvedValue(okResult(FIGURES));
    show();

    expect(
      await screen.findByRole('link', { name: 'View waiting and in-progress submissions' }),
    ).toHaveAttribute('href', '/admin/submissions?status=PENDING_ANALYSIS');
    expect(screen.getByRole('link', { name: 'View failed submissions' })).toHaveAttribute(
      'href',
      '/admin/submissions?status=FAILED',
    );
  });

  it('reloads the figures on Refresh and announces it', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce(okResult(FIGURES));
    mockedGet.mockResolvedValueOnce(okResult({ ...FIGURES, failedSubmissions: 6 }));
    show();
    await screen.findByText('945');
    expect(screen.queryByText('Figures updated')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Refresh' }));

    expect(await screen.findByText('Figures updated')).toBeInTheDocument();
    expect(screen.getByText('6')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Refresh' })).toHaveFocus();
  });

  it('shows no numbers on an error, and Try again loads them', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValueOnce(problem(500, 'INTERNAL_ERROR'));
    mockedGet.mockResolvedValueOnce(okResult(FIGURES));
    show();

    expect(await screen.findByRole('alert')).toHaveTextContent('We couldn’t load the figures.');
    expect(screen.queryByRole('definition')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByText('945')).toBeInTheDocument();
  });

  it('confirms a password change that led here', () => {
    mockedGet.mockReturnValue(new Promise(() => undefined));
    renderRoute(<AdminDashboardPage />, {
      path: '/admin',
      state: { flash: 'Password changed. Other devices have been signed out.' },
    });

    expect(
      screen.getByText('Password changed. Other devices have been signed out.'),
    ).toBeInTheDocument();
  });

  // 012 (FR-017): this month's AI spend against the budget.
  it('shows the AI reviews, without a budget warning while money is left', async () => {
    mockedGet.mockResolvedValue(okResult(FIGURES));
    show();

    expect(await screen.findByText('37 AI reviews')).toBeInTheDocument();
    expect(screen.queryByText('Budget reached')).not.toBeInTheDocument();
  });

  it('says when AI analysis is not set up, beside the figures', async () => {
    mockedGet.mockResolvedValue(okResult({ ...FIGURES, ai: { ...FIGURES.ai, configured: false } }));
    show();

    expect(
      await screen.findByText(
        'AI analysis is not set up. Entries wait until a provider is configured.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByText('37 AI reviews')).toBeInTheDocument();
  });

  it('says nothing about setting up when it is set up', async () => {
    mockedGet.mockResolvedValue(okResult(FIGURES));
    show();

    expect(await screen.findByText('37 AI reviews')).toBeInTheDocument();
    expect(screen.queryByText(/is not set up/)).not.toBeInTheDocument();
  });

  it('says when the budget is reached, in words', async () => {
    mockedGet.mockResolvedValue(
      okResult({ ...FIGURES, ai: { ...FIGURES.ai, monthSpendUsd: '5.00', budgetReached: true } }),
    );
    show();

    expect(await screen.findByText('Budget reached')).toBeInTheDocument();
    expect(
      screen.getByText('New AI reviews are paused until next month or until the budget is raised.'),
    ).toBeInTheDocument();
  });
});
