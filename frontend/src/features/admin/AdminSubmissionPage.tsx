import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useParams } from 'react-router';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { isOpen } from '../submissions/submissionsApi';
import { usePolling } from '../submissions/usePolling';
import {
  type AdminAttempt,
  type AdminFailure,
  type AdminStatus,
  type AdminSubmission,
  getSubmission,
  getSubmissionState,
  retrySubmission,
} from './adminApi';
import {
  categoryLabel,
  formatDateTime,
  OUTCOME_LABELS,
  STATUS_LABELS,
  triggerLabel,
} from './adminMessages';
import '../submissions/submissions.css';
import './admin.css';

type Load =
  | { state: 'loading' }
  | { state: 'not-found' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; submission: AdminSubmission };

/** What the last action or refresh has to say, announced in the live region. */
interface Notice {
  text: string;
  /** The server could not be reached or failed: offer to read the submission again. */
  retryable: boolean;
}

const NOT_FOUND = 'SUBMISSION_NOT_FOUND';

/** The list the administrator came from, if the link said so. */
function cameFrom(state: unknown): AdminStatus | null {
  const from = (state as { from?: unknown } | null)?.from;
  return typeof from === 'string' && from in STATUS_LABELS ? (from as AdminStatus) : null;
}

/**
 * One unfinished submission with its attempt history, and Retry for a failed one (009 FR-013,
 * FR-015, FR-017; contracts/ui-screens.md "Submission details").
 */
export function AdminSubmissionPage() {
  const { id = '' } = useParams();
  const location = useLocation();
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [notice, setNotice] = useState<Notice | null>(null);
  const [busy, setBusy] = useState(false);
  const [pollRound, setPollRound] = useState(0);
  const [attempt, setAttempt] = useState(0);

  const show = useCallback((outcome: Awaited<ReturnType<typeof getSubmission>>) => {
    if (outcome.ok) {
      setLoad({ state: 'loaded', submission: outcome.value });
    } else if (outcome.failure.code === NOT_FOUND) {
      setLoad({ state: 'not-found' });
    } else {
      const message = outcome.failure.message ?? '';
      // Keep showing the last known state; say why it did not update.
      setLoad((previous) => (previous.state === 'loaded' ? previous : { state: 'error', message }));
      setNotice({ text: message, retryable: true });
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    void getSubmission(id).then((outcome) => {
      if (!cancelled) {
        show(outcome);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [id, attempt, show]);

  const refresh = useCallback(async () => {
    show(await getSubmission(id));
  }, [id, show]);

  const submission = load.state === 'loaded' ? load.submission : null;
  const shownRef = useRef(submission);
  useEffect(() => {
    shownRef.current = submission;
  });

  /**
   * Polls the unaudited status and reads the audited details again only when it has changed, so
   * an open page does not add an audit entry on every poll (FR-018).
   */
  const follow = useCallback(async () => {
    const outcome = await getSubmissionState(id);
    const shown = shownRef.current;
    if (!outcome.ok) {
      show({ ok: false, failure: outcome.failure });
    } else if (
      shown === null ||
      outcome.value.status !== shown.status ||
      outcome.value.statusChangedAt !== shown.statusChangedAt
    ) {
      await refresh();
    }
  }, [id, show, refresh]);

  usePolling(follow, submission !== null && isOpen(submission.status), pollRound);

  async function retry() {
    setBusy(true);
    setNotice(null);
    const outcome = await retrySubmission(id);
    setBusy(false);
    if (outcome.ok) {
      setLoad({ state: 'loaded', submission: outcome.value });
      setNotice({
        text: outcome.accepted
          ? 'Analysis queued again.'
          : 'This submission is already being analysed.',
        retryable: false,
      });
      setPollRound((value) => value + 1);
      return;
    }
    refused(outcome.failure);
  }

  function refused(failure: AdminFailure) {
    switch (failure.code) {
      case NOT_FOUND:
        setLoad({ state: 'not-found' });
        return;
      case 'SUBMISSION_STATUS_CONFLICT': {
        const now = failure.currentStatus;
        setNotice({
          text:
            'This submission is no longer failed.' +
            (now === undefined ? '' : ` It is now ${STATUS_LABELS[now]}.`),
          retryable: false,
        });
        void refresh();
        return;
      }
      case 'ADMIN_RETRY_THROTTLED': {
        const seconds = failure.retryAfterSeconds ?? 60;
        setNotice({
          text: `Too many retries. Try again in ${String(seconds)} ${seconds === 1 ? 'second' : 'seconds'}.`,
          retryable: false,
        });
        return;
      }
      default:
        setNotice({ text: failure.message ?? '', retryable: failure.transient });
    }
  }

  function reload() {
    setNotice(null);
    if (submission === null) {
      setLoad({ state: 'loading' });
      setAttempt((value) => value + 1);
    } else {
      void refresh();
      setPollRound((value) => value + 1);
    }
  }

  const status = cameFrom(location.state) ?? submission?.status ?? 'FAILED';
  const back = (
    <p>
      <Link className="nav-link back-link" to={`/admin/submissions?status=${status}`}>
        <Icon name="chevron" />
        Back to AI analysis
      </Link>
    </p>
  );

  if (load.state === 'not-found') {
    return (
      <PageShell title="This submission no longer exists" wide>
        {back}
      </PageShell>
    );
  }

  return (
    <PageShell title="Submission details" wide>
      <div className="stack">
        {back}
        {load.state === 'loading' && <p className="loading-line">Loading submission…</p>}
        {/* One polite live region for every result (FR-017, NFR-A11Y-01). */}
        <p role="status" className={notice === null ? 'visually-hidden' : 'notice'}>
          {notice?.text}
        </p>
        {notice?.retryable === true && (
          <div className="form__actions">
            <button type="button" className="button button--secondary" onClick={reload}>
              Try again
            </button>
          </div>
        )}
        {submission !== null && (
          <div className="admin-detail">
            <dl className="admin-summary">
              <dt>Status</dt>
              <dd className={`admin-status admin-status--${submission.status.toLowerCase()}`}>
                {STATUS_LABELS[submission.status]}
              </dd>
              <dt>Owner</dt>
              <dd>{submission.ownerUsername}</dd>
              <dt>Submitted</dt>
              <dd>{formatDateTime(submission.submittedAt)}</dd>
              <dt>Last change</dt>
              <dd>{formatDateTime(submission.statusChangedAt)}</dd>
            </dl>
            {submission.status === 'FAILED' && (
              <div className="form__actions">
                <button
                  type="button"
                  className="button button--primary"
                  disabled={busy}
                  onClick={() => void retry()}
                >
                  {busy ? 'Retrying…' : 'Retry analysis'}
                </button>
              </div>
            )}
            <div className="admin-detail__text stack">
              <EntryText name="title" label="Title" text={submission.title} />
              <EntryText name="ingredients" label="Ingredients" text={submission.ingredients} />
              <EntryText name="method" label="Method" text={submission.method} />
            </div>
            <Attempts attempts={submission.attempts} />
          </div>
        )}
      </div>
    </PageShell>
  );
}

/** One of the owner's texts, as plain text. Older entries have only a method. */
function EntryText({ name, label, text }: { name: string; label: string; text: string | null }) {
  if (text === null) {
    return null;
  }
  return (
    <section aria-labelledby={`entry-${name}-heading`}>
      <h2 id={`entry-${name}-heading`}>{label}</h2>
      <p className="original-text">{text}</p>
    </section>
  );
}

function Attempts({ attempts }: { attempts: AdminAttempt[] }) {
  return (
    <section aria-labelledby="attempts-heading">
      <h2 id="attempts-heading">Attempts</h2>
      {attempts.length === 0 ? (
        <p>No analysis has started yet.</p>
      ) : (
        // Focusable so a keyboard user can scroll a table wider than the screen.
        <div className="admin-table-scroll" role="region" aria-label="Attempts table" tabIndex={0}>
          <table className="admin-table admin-table--stack">
            <thead>
              <tr>
                <th scope="col">#</th>
                <th scope="col">Triggered by</th>
                <th scope="col">Started</th>
                <th scope="col">Ended</th>
                <th scope="col">Outcome</th>
                <th scope="col">Failure</th>
              </tr>
            </thead>
            <tbody>
              {attempts.map((item) => (
                <tr key={item.number}>
                  <th scope="row">{item.number}</th>
                  <td data-label="Triggered by">
                    {triggerLabel(item.trigger, item.triggeredByUsername)}
                  </td>
                  <td data-label="Started">{formatDateTime(item.startedAt)}</td>
                  <td data-label="Ended">
                    {item.finishedAt === null ? '—' : formatDateTime(item.finishedAt)}
                  </td>
                  <td data-label="Outcome">{OUTCOME_LABELS[item.outcome]}</td>
                  <td data-label="Failure">
                    {item.failureCategory === null ? (
                      '—'
                    ) : (
                      <>
                        <strong>{categoryLabel(item.failureCategory)}</strong>
                        {item.failureDetail !== null && (
                          <span className="admin-table__detail">{item.failureDetail}</span>
                        )}
                      </>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
