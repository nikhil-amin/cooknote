import { useEffect, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';
import { type AdminStatus, type AdminSummary, listSubmissions } from './adminApi';
import { formatDateTime, STATUS_LABELS } from './adminMessages';
import './admin.css';

const STATUSES: AdminStatus[] = ['PENDING_ANALYSIS', 'PROCESSING', 'FAILED'];

const EMPTY: Record<AdminStatus, string> = {
  PENDING_ANALYSIS: 'No submissions are waiting right now.',
  PROCESSING: 'No submissions are being analysed right now.',
  FAILED: 'No failed submissions right now.',
};

/** Failed is what an administrator comes for, so it is the default and the fallback. */
function statusFrom(value: string | null): AdminStatus {
  return STATUSES.find((status) => status === value) ?? 'FAILED';
}

/** Unfinished submissions by status (009 FR-011; contracts/ui-screens.md "AI analysis list"). */
export function AdminSubmissionsPage() {
  const [params] = useSearchParams();
  const status = statusFrom(params.get('status'));

  return (
    <PageShell title="AI analysis" documentTitle={`AI analysis – ${STATUS_LABELS[status]}`} wide>
      <div className="stack">
        <nav aria-label="Submission status">
          <ul className="admin-tabs">
            {STATUSES.map((value) => (
              <li key={value}>
                <Link
                  className="admin-tabs__link"
                  to={`/admin/submissions?status=${value}`}
                  aria-current={value === status ? 'page' : undefined}
                >
                  {STATUS_LABELS[value]}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
        {/* A new status starts again from nothing. */}
        <StatusList key={status} status={status} />
      </div>
    </PageShell>
  );
}

type Load =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; items: AdminSummary[]; nextCursor: string | null };

function StatusList({ status }: { status: AdminStatus }) {
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [moreBusy, setMoreBusy] = useState(false);
  const [moreError, setMoreError] = useState<string | null>(null);
  // The first row of the page just added, which takes focus.
  const [focusId, setFocusId] = useState<string | null>(null);
  const focusRef = useRef<HTMLAnchorElement>(null);

  useEffect(() => {
    let cancelled = false;
    void listSubmissions(status, null).then((outcome) => {
      if (cancelled) {
        return;
      }
      setLoad(
        outcome.ok
          ? { state: 'loaded', ...outcome.value }
          : { state: 'error', message: outcome.failure.message ?? '' },
      );
    });
    return () => {
      cancelled = true;
    };
  }, [status, attempt]);

  useEffect(() => {
    focusRef.current?.focus();
  }, [focusId]);

  async function loadMore() {
    if (load.state !== 'loaded' || load.nextCursor === null || moreBusy) {
      return;
    }
    setMoreBusy(true);
    setMoreError(null);
    const outcome = await listSubmissions(status, load.nextCursor);
    setMoreBusy(false);
    if (!outcome.ok) {
      setMoreError(outcome.failure.message ?? '');
      return;
    }
    const { items, nextCursor } = outcome.value;
    setLoad({ state: 'loaded', items: [...load.items, ...items], nextCursor });
    setFocusId(items[0]?.id ?? null);
  }

  if (load.state === 'loading') {
    return (
      <p className="loading-line" role="status">
        Loading submissions…
      </p>
    );
  }
  if (load.state === 'error') {
    return (
      <EmptyState
        icon="alert"
        tone="error"
        action={
          <button
            type="button"
            className="button button--secondary"
            onClick={() => {
              setLoad({ state: 'loading' });
              setAttempt((value) => value + 1);
            }}
          >
            Try again
          </button>
        }
      >
        <p role="alert">{load.message}</p>
      </EmptyState>
    );
  }
  if (load.items.length === 0 && load.nextCursor === null) {
    return (
      <EmptyState icon="check">
        <p>{EMPTY[status]}</p>
      </EmptyState>
    );
  }
  return (
    <>
      <div className="admin-table-scroll" role="region" aria-label="Submissions table" tabIndex={0}>
        <table className="admin-table admin-table--stack">
          <caption>{STATUS_LABELS[status]} submissions</caption>
          <thead>
            <tr>
              <th scope="col">Title</th>
              <th scope="col">Owner</th>
              <th scope="col">Submitted</th>
              <th scope="col">Last change</th>
              <th scope="col">Attempts</th>
            </tr>
          </thead>
          <tbody>
            {load.items.map((item) => (
              <tr key={item.id}>
                <td>
                  <Link
                    ref={item.id === focusId ? focusRef : undefined}
                    className="nav-link"
                    to={`/admin/submissions/${item.id}`}
                    state={{ from: status }}
                  >
                    {item.title}
                  </Link>
                </td>
                <td data-label="Owner">{item.ownerUsername}</td>
                <td data-label="Submitted">{formatDateTime(item.submittedAt)}</td>
                <td data-label="Last change">{formatDateTime(item.statusChangedAt)}</td>
                <td data-label="Attempts">{item.attemptCount}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {moreError !== null && (
        <p className="notice notice--warning" role="alert">
          {moreError}
        </p>
      )}
      {load.nextCursor !== null && (
        <div className="form__actions list-more">
          {/* aria-disabled, not disabled, so focus stays here while loading. */}
          <button
            type="button"
            className="button button--secondary"
            aria-disabled={moreBusy ? true : undefined}
            onClick={() => void loadMore()}
          >
            {moreBusy ? 'Loading…' : 'Load more'}
          </button>
        </div>
      )}
    </>
  );
}
