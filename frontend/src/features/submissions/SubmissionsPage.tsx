import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router';
import { PageShell } from '../../components/PageShell';
import {
  isOpen,
  listSubmissions,
  PAGE_SIZE,
  type SubmissionStatus,
  type SubmissionSummary,
} from './submissionsApi';
import { usePolling } from './usePolling';
import './submissions.css';

/** Status in words plus an icon, so colour is never the only signal (NFR-A11Y-01). */
export const CARD_STATUS: Record<SubmissionStatus, { text: string; icon: string }> = {
  PENDING_ANALYSIS: { text: 'Waiting to be analysed', icon: '…' },
  PROCESSING: { text: 'Analysing', icon: '↻' },
  FAILED: { text: 'Analysis failed', icon: '!' },
  ANALYSIS_READY: { text: 'Draft ready', icon: '✓' },
  SAVED: { text: 'Saved', icon: '✓' },
};

const RELATIVE = new Intl.RelativeTimeFormat('en', { numeric: 'auto' });
const ABSOLUTE = new Intl.DateTimeFormat('en', { dateStyle: 'medium', timeStyle: 'short' });

/** "2 minutes ago", "yesterday"…, relative to `now`. */
export function relativeTime(iso: string, now: number = Date.now()): string {
  const seconds = Math.round((new Date(iso).getTime() - now) / 1000);
  const steps: [Intl.RelativeTimeFormatUnit, number][] = [
    ['second', 60],
    ['minute', 60],
    ['hour', 24],
    ['day', 7],
    ['week', 4.35],
    ['month', 12],
    ['year', Number.POSITIVE_INFINITY],
  ];
  let value = seconds;
  for (const [unit, size] of steps) {
    if (Math.abs(value) < size) {
      return RELATIVE.format(Math.round(value), unit);
    }
    value /= size;
  }
  return RELATIVE.format(Math.round(value), 'year');
}

type Load =
  | { state: 'loading' }
  | { state: 'error'; message: string }
  | { state: 'loaded'; items: SubmissionSummary[]; hasMore: boolean; page: number };

/** Pending AI submissions (FR-020; contracts/ui-screens.md). */
export function SubmissionsPage() {
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [moreBusy, setMoreBusy] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    void listSubmissions(0).then((outcome) => {
      if (cancelled) {
        return;
      }
      setLoad(
        outcome.ok
          ? { state: 'loaded', items: outcome.value.items, hasMore: outcome.value.hasMore, page: 0 }
          : { state: 'error', message: outcome.failure.message ?? '' },
      );
    });
    return () => {
      cancelled = true;
    };
  }, []);

  const items = load.state === 'loaded' ? load.items : [];
  const loadedPage = load.state === 'loaded' ? load.page : 0;

  // Re-reads everything loaded so far while any shown item is still being analysed.
  const refresh = useCallback(async () => {
    const size = Math.min(50, Math.max(PAGE_SIZE, (loadedPage + 1) * PAGE_SIZE));
    const outcome = await listSubmissions(0, size);
    if (outcome.ok) {
      setLoad({
        state: 'loaded',
        items: outcome.value.items,
        hasMore: outcome.value.hasMore,
        page: Math.ceil(outcome.value.items.length / PAGE_SIZE) - 1,
      });
    }
  }, [loadedPage]);
  usePolling(
    refresh,
    items.some((item) => isOpen(item.status)),
  );

  async function loadMore() {
    if (load.state !== 'loaded') {
      return;
    }
    setMoreBusy(true);
    setMessage(null);
    const outcome = await listSubmissions(load.page + 1);
    setMoreBusy(false);
    if (!outcome.ok) {
      setMessage(outcome.failure.message ?? null);
      return;
    }
    const known = new Set(load.items.map((item) => item.id));
    setLoad({
      state: 'loaded',
      items: [...load.items, ...outcome.value.items.filter((item) => !known.has(item.id))],
      hasMore: outcome.value.hasMore,
      page: load.page + 1,
    });
  }

  return (
    <PageShell title="Pending AI submissions" wide>
      {load.state === 'loading' && <p role="status">Loading…</p>}
      {load.state === 'error' && <p className="notice notice--warning">{load.message}</p>}
      {load.state === 'loaded' && items.length === 0 && (
        <div className="stack">
          <p>No recipes waiting. Add a recipe to get started.</p>
          <p>
            <Link className="button button--primary button-link" to="/recipes/new">
              Add Recipe
            </Link>
          </p>
        </div>
      )}
      {items.length > 0 && (
        <div className="stack">
          <ul className="submission-cards">
            {items.map((item) => (
              <SubmissionCard key={item.id} item={item} />
            ))}
          </ul>
          {message !== null && <p className="notice notice--warning">{message}</p>}
          {load.state === 'loaded' && load.hasMore && (
            <div className="form__actions">
              <button
                type="button"
                className="button button--secondary"
                disabled={moreBusy}
                onClick={() => void loadMore()}
              >
                {moreBusy ? 'Loading…' : 'Load more'}
              </button>
            </div>
          )}
        </div>
      )}
      <p>
        <Link className="nav-link" to="/">
          Back to the start page
        </Link>
      </p>
    </PageShell>
  );
}

function SubmissionCard({ item }: { item: SubmissionSummary }) {
  const status = CARD_STATUS[item.status];
  const previewId = `preview-${item.id}`;
  return (
    <li className="submission-card">
      <p className="submission-card__status">
        <span
          className={
            item.status === 'FAILED'
              ? 'submission-card__icon submission-card__icon--failed'
              : 'submission-card__icon'
          }
          aria-hidden="true"
        >
          {status.icon}
        </span>
        {status.text}
      </p>
      <p>
        Submitted{' '}
        <time dateTime={item.submittedAt} title={ABSOLUTE.format(new Date(item.submittedAt))}>
          {relativeTime(item.submittedAt)}
        </time>
      </p>
      <p id={previewId} className="submission-card__preview">
        {item.textPreview}
      </p>
      <p>
        <Link className="nav-link" to={`/submissions/${item.id}`} aria-describedby={previewId}>
          {item.status === 'ANALYSIS_READY' ? 'Review draft' : 'View submission'}
        </Link>
      </p>
    </li>
  );
}
