import { useCallback, useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { PageShell } from '../../components/PageShell';
import { RetryCountdown } from './RetryCountdown';
import { OriginalText, SubmissionNotFound } from './SubmissionNotFound';
import {
  getSubmission,
  isOpen,
  retrySubmission,
  type Submission,
  type SubmissionFailure,
} from './submissionsApi';
import { usePolling } from './usePolling';
import './submissions.css';

export const STATUS_TEXT = {
  PENDING_ANALYSIS: 'Waiting to be analysed…',
  PROCESSING: 'Analysing your recipe…',
  ANALYSIS_READY: 'Your recipe draft is ready.',
  FAILED: 'We couldn’t analyse this recipe.',
  SAVED: 'Recipe saved. Only you can see it.',
} as const;

export const LIMIT_MESSAGE =
  'This submission has reached its retry limit. Copy your text into a new recipe to try again.';

type Load =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; submission: Submission };

/**
 * One submission: progress while it is analysed, the failed state with retry, the ready state
 * and the saved confirmation (FR-007, FR-014–FR-018, FR-025; contracts/ui-screens.md).
 */
export function SubmissionPage() {
  const { id = '' } = useParams();
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [message, setMessage] = useState<string | null>(null);
  const [retryBusy, setRetryBusy] = useState(false);
  const [pollRound, setPollRound] = useState(0);
  // A 429 or a still-running cooldown after a re-read restarts the countdown with a new key.
  const [countdown, setCountdown] = useState<{ key: number; seconds: number } | null>(null);

  const refresh = useCallback(async () => {
    const outcome = await getSubmission(id);
    if (outcome.ok) {
      setLoad({ state: 'loaded', submission: outcome.value });
      return outcome.value;
    }
    if (outcome.failure.code === 'SUBMISSION_NOT_FOUND') {
      setLoad({ state: 'not-found' });
    } else {
      // Keep showing the last known state; say why it did not update.
      setLoad((previous) =>
        previous.state === 'loaded'
          ? previous
          : { state: 'error', message: outcome.failure.message ?? '' },
      );
      setMessage(outcome.failure.message ?? null);
    }
    return null;
  }, [id]);

  useEffect(() => {
    let cancelled = false;
    void getSubmission(id).then((outcome) => {
      if (cancelled) {
        return;
      }
      if (outcome.ok) {
        setLoad({ state: 'loaded', submission: outcome.value });
      } else if (outcome.failure.code === 'SUBMISSION_NOT_FOUND') {
        setLoad({ state: 'not-found' });
      } else {
        setLoad({ state: 'error', message: outcome.failure.message ?? '' });
      }
    });
    return () => {
      cancelled = true;
    };
  }, [id]);

  const submission = load.state === 'loaded' ? load.submission : null;
  usePolling(refresh, submission !== null && isOpen(submission.status), pollRound);

  async function retry() {
    setRetryBusy(true);
    setMessage(null);
    const outcome = await retrySubmission(id);
    setRetryBusy(false);
    if (outcome.ok) {
      setCountdown(null);
      setLoad({ state: 'loaded', submission: outcome.value });
      setPollRound((value) => value + 1);
      return;
    }
    handleRetryFailure(outcome.failure);
  }

  function handleRetryFailure(failure: SubmissionFailure) {
    switch (failure.code) {
      case 'RETRY_NOT_YET_AVAILABLE':
        setCountdown((previous) => ({
          key: (previous?.key ?? 0) + 1,
          seconds: failure.retryAfterSeconds ?? 1,
        }));
        return;
      case 'RETRY_LIMIT_REACHED':
      case 'SUBMISSION_STATUS_CONFLICT':
        void refresh().then((current) => {
          if (current !== null && isOpen(current.status)) {
            setPollRound((value) => value + 1);
          }
        });
        return;
      case 'SUBMISSION_NOT_FOUND':
        setLoad({ state: 'not-found' });
        return;
      default:
        setMessage(failure.message ?? null);
    }
  }

  async function countdownElapsed() {
    const current = await refresh();
    const seconds = current?.retry?.availableInSeconds ?? 0;
    if (current?.retry?.allowed === true) {
      setCountdown(null);
      return;
    }
    if (current?.status === 'FAILED' && current.retry?.allowed === false && seconds > 0) {
      setCountdown((previous) => ({ key: (previous?.key ?? 0) + 1, seconds }));
    }
  }

  return (
    <PageShell title="Recipe submission" wide>
      {load.state === 'loading' && <p role="status">Loading…</p>}
      {load.state === 'not-found' && <SubmissionNotFound />}
      {load.state === 'error' && <p className="notice notice--warning">{load.message}</p>}
      {submission !== null && (
        <div className="stack">
          {message !== null && <p className="notice notice--warning">{message}</p>}
          <StatusView
            submission={submission}
            retryBusy={retryBusy}
            countdown={countdown}
            onRetry={() => void retry()}
            onCountdownElapsed={() => void countdownElapsed()}
          />
          <p>
            <Link className="nav-link" to="/submissions">
              Pending AI submissions
            </Link>
          </p>
        </div>
      )}
    </PageShell>
  );
}

function StatusView({
  submission,
  retryBusy,
  countdown,
  onRetry,
  onCountdownElapsed,
}: {
  submission: Submission;
  retryBusy: boolean;
  countdown: { key: number; seconds: number } | null;
  onRetry: () => void;
  onCountdownElapsed: () => void;
}) {
  const { status } = submission;
  return (
    <>
      {/* One polite live region for every status change (FR-007, NFR-A11Y-01). */}
      <div role="status" aria-live="polite" className="status-line">
        {isOpen(status) && <span className="progress-indicator" aria-hidden="true" />}
        <span>{STATUS_TEXT[status]}</span>
      </div>
      {status === 'ANALYSIS_READY' && (
        <p>
          <Link
            className="button button--primary button-link"
            to={`/submissions/${submission.id}/review`}
          >
            Review draft
          </Link>
        </p>
      )}
      {status === 'SAVED' && (
        <ul className="link-list">
          {submission.recipeId !== null && (
            <li>
              <Link className="nav-link" to={`/recipes/${submission.recipeId}`}>
                View recipe
              </Link>
            </li>
          )}
          <li>
            <Link className="nav-link" to="/">
              My Recipes
            </Link>
          </li>
          <li>
            <Link className="nav-link" to="/recipes/new">
              Add another recipe
            </Link>
          </li>
        </ul>
      )}
      {status === 'FAILED' && (
        <FailedView
          submission={submission}
          retryBusy={retryBusy}
          countdown={countdown}
          onRetry={onRetry}
          onCountdownElapsed={onCountdownElapsed}
        />
      )}
      {status !== 'FAILED' && <OriginalText text={submission.originalText} collapsible />}
    </>
  );
}

function FailedView({
  submission,
  retryBusy,
  countdown,
  onRetry,
  onCountdownElapsed,
}: {
  submission: Submission;
  retryBusy: boolean;
  countdown: { key: number; seconds: number } | null;
  onRetry: () => void;
  onCountdownElapsed: () => void;
}) {
  const [copied, setCopied] = useState<string | null>(null);
  const retry = submission.retry;
  const atLimit = retry !== null && retry.availableInSeconds === null;
  const seconds = countdown?.seconds ?? retry?.availableInSeconds ?? 0;
  const countdownKey = `${submission.statusChangedAt}-${String(countdown?.key ?? 0)}`;
  const coolingDown = countdown !== null ? seconds > 0 : retry !== null && !retry.allowed;

  async function copy() {
    try {
      await navigator.clipboard.writeText(submission.originalText);
      setCopied('Text copied.');
    } catch {
      setCopied('Copying is not available here. Select the text and copy it instead.');
    }
  }

  return (
    <>
      {submission.failure?.kind === 'ANALYSER_UNAVAILABLE' && (
        <p className="failure-message">
          <strong>The analyser was unavailable.</strong>
        </p>
      )}
      <OriginalText text={submission.originalText} collapsible={false} />
      <div className="form__actions">
        <button type="button" className="button button--secondary" onClick={() => void copy()}>
          Copy text
        </button>
        <p role="status">{copied}</p>
      </div>
      {retry !== null && (
        <p>
          Retries used: {String(retry.retriesUsed)} of {String(retry.maxRetries)}
        </p>
      )}
      {atLimit ? (
        <div className="stack">
          <p className="notice notice--warning">{LIMIT_MESSAGE}</p>
          <p>
            <Link className="nav-link" to="/recipes/new">
              Add a recipe
            </Link>
          </p>
        </div>
      ) : (
        <div className="stack">
          {retry !== null && (
            <RetryCountdown key={countdownKey} seconds={seconds} onElapsed={onCountdownElapsed} />
          )}
          <div className="form__actions">
            <button
              type="button"
              className="button button--primary"
              disabled={retryBusy || coolingDown}
              onClick={onRetry}
            >
              {retryBusy ? 'Retrying…' : 'Retry Analysis'}
            </button>
          </div>
        </div>
      )}
    </>
  );
}
