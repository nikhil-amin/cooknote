import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getJson, postJson } from '../../api/client';
import { renderRoute } from '../../test/renderRoute';
import { LIMIT_MESSAGE, STATUS_TEXT, SubmissionPage } from './SubmissionPage';
import { failed, ID, okResult, problem, ready, submission, TEXT } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);

function show() {
  return renderRoute(<SubmissionPage />, { path: '/submissions/:id', url: `/submissions/${ID}` });
}

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

describe('SubmissionPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
    vi.useRealTimers();
  });

  it('shows the pending text in a polite live region with the original text', async () => {
    mockedGet.mockResolvedValue(okResult(submission()));
    show();

    const text = await screen.findByText(STATUS_TEXT.PENDING_ANALYSIS);
    expect(text).toBeVisible();
    expect(text.closest('[role="status"]')).toHaveAttribute('aria-live', 'polite');
    expect(screen.getByText('Your original text')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith(`/api/v1/submissions/${ID}`);
    expect(screen.getByRole('link', { name: 'Pending AI submissions' })).toHaveAttribute(
      'href',
      '/submissions',
    );
  });

  it('polls through processing and stops at ready, offering Review draft', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    mockedGet
      .mockResolvedValueOnce(okResult(submission()))
      .mockResolvedValueOnce(okResult(submission({ status: 'PROCESSING' })))
      .mockResolvedValueOnce(okResult(ready()));
    show();

    expect(await screen.findByText(STATUS_TEXT.PENDING_ANALYSIS)).toBeVisible();
    await advance(1_000);
    expect(screen.getByText(STATUS_TEXT.PROCESSING)).toBeVisible();
    await advance(1_500);
    expect(screen.getByText(STATUS_TEXT.ANALYSIS_READY)).toBeVisible();
    expect(screen.getByRole('link', { name: 'Review draft' })).toHaveAttribute(
      'href',
      `/submissions/${ID}/review`,
    );

    await advance(60_000);
    expect(mockedGet).toHaveBeenCalledTimes(3);
  });

  it('shows the saved confirmation with its links', async () => {
    mockedGet.mockResolvedValue(okResult(submission({ status: 'SAVED', recipeId: 'r-1' })));
    show();

    expect(await screen.findByText('Recipe saved. Only you can see it.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'View recipe' })).toHaveAttribute(
      'href',
      '/recipes/r-1',
    );
    expect(screen.getByRole('link', { name: 'My Recipes' })).toHaveAttribute('href', '/');
    expect(screen.getByRole('link', { name: 'Add another recipe' })).toHaveAttribute(
      'href',
      '/recipes/new',
    );
    expect(screen.getByRole('link', { name: 'Pending AI submissions' })).toBeVisible();
  });

  it('shows the not-found message for an unknown or foreign submission', async () => {
    mockedGet.mockResolvedValue(problem(404, 'SUBMISSION_NOT_FOUND'));
    show();

    expect(await screen.findByText('This submission could not be found.')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Pending AI submissions' })).toBeVisible();
  });

  describe('failed', () => {
    it('shows the failure, the full original text, Copy text and the retries used', async () => {
      mockedGet.mockResolvedValue(okResult(failed({ retriesUsed: 1 }, 'ANALYSER_UNAVAILABLE')));
      show();

      expect(await screen.findByText(STATUS_TEXT.FAILED)).toBeVisible();
      expect(screen.getByText('The analyser was unavailable.')).toBeVisible();
      const original = screen.getByRole('region', { name: 'Your original text' });
      expect(within(original).getByText(/Paneer curry/)).toHaveTextContent(TEXT.replace('\n', ' '));
      expect(screen.getByRole('button', { name: 'Copy text' })).toBeVisible();
      expect(screen.getByText('Retries used: 1 of 5')).toBeVisible();
    });

    it('does not say the analyser was unavailable for a rejected output', async () => {
      mockedGet.mockResolvedValue(okResult(failed()));
      show();

      expect(await screen.findByText(STATUS_TEXT.FAILED)).toBeVisible();
      expect(screen.queryByText('The analyser was unavailable.')).not.toBeInTheDocument();
    });

    it('copies the original text', async () => {
      const user = userEvent.setup();
      const writeText = vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
      mockedGet.mockResolvedValue(okResult(failed()));
      show();

      await user.click(await screen.findByRole('button', { name: 'Copy text' }));

      expect(writeText).toHaveBeenCalledWith(TEXT);
      expect(await screen.findByText('Text copied.')).toBeVisible();
    });

    it('counts down, enables retry at zero and polls the new attempt to ready', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true });
      const user = userEvent.setup({ advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
      mockedGet
        .mockResolvedValueOnce(okResult(failed({ availableInSeconds: 2 })))
        .mockResolvedValueOnce(okResult(failed({ allowed: true, availableInSeconds: 0 })))
        .mockResolvedValueOnce(okResult(ready()));
      mockedPost.mockResolvedValue(okResult(submission(), 202));
      show();

      expect(await screen.findByText('You can retry in 2 s')).toBeVisible();
      expect(screen.getByText('You can retry in 2 seconds.')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Retry Analysis' })).toBeDisabled();
      await advance(1_000);
      expect(screen.getByText('You can retry in 1 s')).toBeVisible();
      await advance(1_000);
      expect(screen.getByText('You can retry now.')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Retry Analysis' })).toBeEnabled();

      await user.click(screen.getByRole('button', { name: 'Retry Analysis' }));
      expect(mockedPost).toHaveBeenCalledWith(`/api/v1/submissions/${ID}/retry`);
      expect(await screen.findByText(STATUS_TEXT.PENDING_ANALYSIS)).toBeVisible();
      await advance(1_000);
      expect(screen.getByText(STATUS_TEXT.ANALYSIS_READY)).toBeVisible();
    });

    it('restarts the countdown from retryAfterSeconds on 429', async () => {
      const user = userEvent.setup();
      mockedGet.mockResolvedValue(okResult(failed({ allowed: true, availableInSeconds: 0 })));
      mockedPost.mockResolvedValue(
        problem(429, 'RETRY_NOT_YET_AVAILABLE', { retryAfterSeconds: 7 }),
      );
      show();

      await user.click(await screen.findByRole('button', { name: 'Retry Analysis' }));

      expect(await screen.findByText('You can retry in 7 s')).toBeVisible();
      expect(screen.getByRole('button', { name: 'Retry Analysis' })).toBeDisabled();
    });

    it('re-reads and shows the limit message on RETRY_LIMIT_REACHED', async () => {
      const user = userEvent.setup();
      mockedGet
        .mockResolvedValueOnce(
          okResult(failed({ allowed: true, availableInSeconds: 0, retriesUsed: 4 })),
        )
        .mockResolvedValueOnce(
          okResult(failed({ allowed: false, availableInSeconds: null, retriesUsed: 5 })),
        );
      mockedPost.mockResolvedValue(problem(409, 'RETRY_LIMIT_REACHED'));
      show();

      await user.click(await screen.findByRole('button', { name: 'Retry Analysis' }));

      expect(await screen.findByText(LIMIT_MESSAGE)).toBeVisible();
      expect(screen.queryByRole('button', { name: 'Retry Analysis' })).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Add a recipe' })).toHaveAttribute(
        'href',
        '/recipes/new',
      );
      expect(screen.getByText('Retries used: 5 of 5')).toBeVisible();
    });

    it('re-reads on a status conflict and shows the current state', async () => {
      const user = userEvent.setup();
      mockedGet
        .mockResolvedValueOnce(okResult(failed({ allowed: true, availableInSeconds: 0 })))
        .mockResolvedValueOnce(okResult(ready()));
      mockedPost.mockResolvedValue(
        problem(409, 'SUBMISSION_STATUS_CONFLICT', { currentStatus: 'ANALYSIS_READY' }),
      );
      show();

      await user.click(await screen.findByRole('button', { name: 'Retry Analysis' }));

      expect(await screen.findByText(STATUS_TEXT.ANALYSIS_READY)).toBeVisible();
    });
  });
});
