import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { type ApiResult, getJson, postJson } from '../../api/client';
import { makeAuth, renderRoute } from '../../test/renderRoute';
import { AdminSubmissionPage } from './AdminSubmissionPage';
import { adminSubmission, attempt, SUBMISSION_ID } from './testData';

vi.mock('../../api/client', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../../api/client')>();
  return { ...actual, getJson: vi.fn(), postJson: vi.fn() };
});

const mockedGet = vi.mocked(getJson);
const mockedPost = vi.mocked(postJson);

const answer = (body: unknown, status = 200): ApiResult<never> =>
  ({ kind: 'response', ok: status < 300, status, body }) as ApiResult<never>;

const problem = (status: number, code: string, extra: Record<string, unknown> = {}) =>
  answer(
    { type: 'about:blank', title: 'Problem', status, detail: 'Detail.', code, ...extra },
    status,
  );

const UNREACHABLE = 'CookNote can’t reach its server right now. Please try again.';

function show() {
  renderRoute(<AdminSubmissionPage />, {
    path: '/admin/submissions/:id',
    url: `/admin/submissions/${SUBMISSION_ID}`,
    auth: makeAuth({ username: 'kitchen_ops', role: 'ADMIN' }),
  });
}

const retryButton = () => screen.queryByRole('button', { name: 'Retry analysis' });

describe('AdminSubmissionPage', () => {
  afterEach(() => {
    mockedGet.mockReset();
    mockedPost.mockReset();
  });

  it('shows the summary and the original text as plain text', async () => {
    mockedGet.mockResolvedValue(answer(adminSubmission()));

    show();

    expect(await screen.findByText('priya_cooks')).toBeInTheDocument();
    expect(mockedGet).toHaveBeenCalledWith(`/api/v1/admin/submissions/${SUBMISSION_ID}`);
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Submission details');
    expect(screen.getByText(/Chop two <b>onions<\/b>\./)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to AI analysis' })).toHaveAttribute(
      'href',
      '/admin/submissions?status=FAILED',
    );
  });

  it('lists every attempt with who triggered it, its outcome and its failure', async () => {
    mockedGet.mockResolvedValue(
      answer(
        adminSubmission({
          attempts: [
            attempt(),
            attempt({ number: 2, trigger: 'OWNER_RETRY', outcome: 'INTERRUPTED' }),
            attempt({ number: 3, trigger: 'RECOVERY' }),
            attempt({
              number: 4,
              trigger: 'ADMIN_RETRY',
              triggeredByUsername: 'kitchen_ops',
              finishedAt: null,
              outcome: 'IN_PROGRESS',
              failureCategory: null,
              failureDetail: null,
            }),
          ],
        }),
      ),
    );

    show();

    const rows = within(await screen.findByRole('table')).getAllByRole('row');
    expect(rows).toHaveLength(5);
    expect(rows[1]).toHaveTextContent('Submission');
    expect(rows[1]).toHaveTextContent('Failed');
    expect(rows[1]).toHaveTextContent('Provider error');
    expect(rows[1]).toHaveTextContent('Simulated provider error');
    expect(rows[2]).toHaveTextContent('Owner retry');
    expect(rows[2]).toHaveTextContent('Interrupted');
    expect(rows[3]).toHaveTextContent('Automatic recovery');
    expect(rows[4]).toHaveTextContent('Admin retry by kitchen_ops');
    expect(rows[4]).toHaveTextContent('In progress');
    const running = screen.getByRole('row', { name: /Admin retry by kitchen_ops/ });
    expect(within(running).getAllByText('—')).toHaveLength(2);
  });

  it('offers no retry and no draft for a submission ready for review', async () => {
    mockedGet.mockResolvedValue(answer(adminSubmission({ status: 'ANALYSIS_READY' })));

    show();

    expect(await screen.findByText('The owner can now review the draft.')).toBeInTheDocument();
    expect(retryButton()).not.toBeInTheDocument();
    expect(screen.queryByText(/ingredient/i)).not.toBeInTheDocument();
  });

  it('retries, announces it and follows the analysis until it ends', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce(answer(adminSubmission()))
      .mockResolvedValue(answer(adminSubmission({ status: 'ANALYSIS_READY' })));
    mockedPost.mockResolvedValue(answer(adminSubmission({ status: 'PENDING_ANALYSIS' }), 202));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(mockedPost).toHaveBeenCalledWith(`/api/v1/admin/submissions/${SUBMISSION_ID}/retry`);
    expect(screen.getByRole('status')).toHaveTextContent('Analysis queued again.');
    expect(screen.getByText('Waiting')).toBeInTheDocument();
    expect(retryButton()).not.toBeInTheDocument();
    expect(
      await screen.findByText('The owner can now review the draft.', {}, { timeout: 3000 }),
    ).toBeInTheDocument();
  });

  it('polls the unaudited status and reads the details again only when it changes', async () => {
    const user = userEvent.setup();
    const DETAILS = `/api/v1/admin/submissions/${SUBMISSION_ID}`;
    const STATUS = `${DETAILS}/status`;
    const queued = adminSubmission({
      status: 'PENDING_ANALYSIS',
      statusChangedAt: '2026-12-13T09:20:00Z',
    });
    const ready = adminSubmission({
      status: 'ANALYSIS_READY',
      statusChangedAt: '2026-12-13T09:20:05Z',
    });
    let statusReads = 0;
    let detailReads = 0;
    mockedGet.mockImplementation((url: string) => {
      if (url === STATUS) {
        statusReads += 1;
        // Unchanged on the first poll, ready on the second.
        const current = statusReads === 1 ? queued : ready;
        return Promise.resolve(
          answer({
            id: SUBMISSION_ID,
            status: current.status,
            statusChangedAt: current.statusChangedAt,
          }),
        );
      }
      detailReads += 1;
      return Promise.resolve(answer(detailReads === 1 ? adminSubmission() : ready));
    });
    mockedPost.mockResolvedValue(answer(queued, 202));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(
      await screen.findByText('The owner can now review the draft.', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(statusReads).toBe(2);
    // The first view and the one after the status changed; never one per poll.
    expect(detailReads).toBe(2);
  }, 10_000);

  it('shows the not-found state when a poll finds the submission gone', async () => {
    const user = userEvent.setup();
    mockedGet.mockImplementation((url: string) =>
      Promise.resolve(
        url.endsWith('/status') ? problem(404, 'SUBMISSION_NOT_FOUND') : answer(adminSubmission()),
      ),
    );
    mockedPost.mockResolvedValue(answer(adminSubmission({ status: 'PENDING_ANALYSIS' }), 202));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(
      await screen.findByRole(
        'heading',
        { name: 'This submission no longer exists' },
        { timeout: 3000 },
      ),
    ).toBeInTheDocument();
  });

  it('says when the submission is already being analysed', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(answer(adminSubmission()));
    mockedPost.mockResolvedValue(answer(adminSubmission({ status: 'PROCESSING' })));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(screen.getByRole('status')).toHaveTextContent(
      'This submission is already being analysed.',
    );
  });

  it('refreshes when the submission is no longer failed', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce(answer(adminSubmission()))
      .mockResolvedValue(answer(adminSubmission({ status: 'ANALYSIS_READY' })));
    mockedPost.mockResolvedValue(
      problem(409, 'SUBMISSION_STATUS_CONFLICT', { currentStatus: 'ANALYSIS_READY' }),
    );
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(screen.getByRole('status')).toHaveTextContent(
      'This submission is no longer failed. It is now Ready for review.',
    );
    expect(await screen.findByText('The owner can now review the draft.')).toBeInTheDocument();
  });

  it('says how long to wait when throttled', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(answer(adminSubmission()));
    mockedPost.mockResolvedValue(problem(429, 'ADMIN_RETRY_THROTTLED', { retryAfterSeconds: 12 }));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(screen.getByRole('status')).toHaveTextContent(
      'Too many retries. Try again in 12 seconds.',
    );
    expect(retryButton()).toBeEnabled();
  });

  it('shows the not-found state for a submission that is gone', async () => {
    mockedGet.mockResolvedValue(problem(404, 'SUBMISSION_NOT_FOUND'));

    show();

    expect(
      await screen.findByRole('heading', { name: 'This submission no longer exists' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to AI analysis' })).toBeInTheDocument();
  });

  it('shows the not-found state when a retry finds it gone', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(answer(adminSubmission()));
    mockedPost.mockResolvedValue(problem(404, 'SUBMISSION_NOT_FOUND'));
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(
      screen.getByRole('heading', { name: 'This submission no longer exists' }),
    ).toBeInTheDocument();
  });

  it('offers Try again when loading fails, with no partial data', async () => {
    const user = userEvent.setup();
    mockedGet
      .mockResolvedValueOnce({ kind: 'unreachable' })
      .mockResolvedValue(answer(adminSubmission()));
    show();

    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('table')).toBeInTheDocument();
  });

  it('offers Try again when a retry cannot reach the server', async () => {
    const user = userEvent.setup();
    mockedGet.mockResolvedValue(answer(adminSubmission()));
    mockedPost.mockResolvedValue({ kind: 'unreachable' });
    show();

    await user.click(await screen.findByRole('button', { name: 'Retry analysis' }));

    expect(screen.getByRole('status')).toHaveTextContent(UNREACHABLE);
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(mockedGet).toHaveBeenCalledTimes(2);
  });
});
