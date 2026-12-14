import { useCallback, useEffect, useState } from 'react';
import { Link, Navigate, useNavigate, useParams } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { Icon } from '../../components/icons/Icon';
import { PageShell } from '../../components/PageShell';
import { StateBadge } from '../../components/StateBadge';
import { DeleteEntryDialog } from './DeleteEntryDialog';
import { RecipeEntryForm } from './RecipeEntryForm';
import { RetryCountdown } from './RetryCountdown';
import {
  getSubmission,
  isOpen,
  type RecipeEntry,
  retrySubmission,
  type Submission,
  type SubmissionFailure,
  updateEntry,
} from './submissionsApi';
import { usePolling } from './usePolling';
import './submissions.css';

export const STATUS_TEXT = {
  waiting: 'Waiting for the AI review. You can still make changes.',
  reviewing: 'The AI is reviewing your recipe. You can edit it once it is saved.',
  failed: 'The AI review failed.',
  unavailable: 'The analyser was unavailable.',
  fix: 'Fix your recipe and save it, or try again.',
  limit: 'This recipe has reached its retry limit. You can delete it and add it again.',
  lost: 'Your unsaved changes were not kept.',
  notSetUp:
    'AI analysis is not set up yet. You can still change or delete this recipe; it will be' +
    ' analysed once AI is set up.',
  dailyNow: 'Daily analysis limit reached. You can retry now.',
} as const;

export const SAVED_MESSAGE = 'Changes saved.';
export const CONFLICT_MESSAGE = 'This recipe was changed somewhere else.';
export const DELETED_MESSAGE = 'Recipe deleted.';

const CLOCK_TIME = new Intl.DateTimeFormat('en-GB', {
  hour: '2-digit',
  minute: '2-digit',
  hourCycle: 'h23',
});
const UTC_DAY = new Intl.DateTimeFormat('en-GB', {
  day: 'numeric',
  month: 'long',
  timeZone: 'UTC',
});

/** When a limit ends, by this device's clock; null when no time is given. */
function endOfBlock(submission: Submission): number | null {
  const seconds = submission.retry?.availableInSeconds;
  return seconds === undefined || seconds === null ? null : Date.now() + seconds * 1_000;
}

/** Why the next analysis is blocked, or null (012 and 014 contracts/ui-screens.md). */
function limitText(submission: Submission, until: number | null): string | null {
  const blockedBy = submission.retry?.blockedBy;
  // At the retry limit the entry cannot be changed, so the limit's own text applies.
  if (blockedBy === 'NOT_CONFIGURED' && submission.lockReason !== 'RETRY_LIMIT_REACHED') {
    return STATUS_TEXT.notSetUp;
  }
  if (blockedBy === 'BUDGET' && until !== null) {
    // The budget comes back at the start of a UTC month.
    return (
      `AI review is paused until ${UTC_DAY.format(until)}. It may resume sooner if the budget is` +
      ' raised. Your recipe is saved.'
    );
  }
  if (blockedBy === 'DAILY_LIMIT' && until !== null) {
    // Up to the next minute, so "after" is true; the slack absorbs the time the answer took.
    const minute = Math.ceil((until - 2_000) / 60_000) * 60_000;
    return `Daily analysis limit reached. You can retry after ${CLOCK_TIME.format(minute)}.`;
  }
  return null;
}

/** What the page shows: the server's entry, and what the owner has typed on top of it. */
interface View {
  submission: Submission;
  /** The texts as loaded, with their version: what an edit is made against. */
  base: RecipeEntry;
  version: number;
  entry: RecipeEntry;
  photo: File | null;
  removePhoto: boolean;
  /** When the current limit ends, worked out when the entry was read. */
  blockedUntil: number | null;
  /** Typing was dropped because the entry became read-only. */
  lost: boolean;
}

type Load =
  { state: 'loading' } | { state: 'not-found' } | { state: 'error'; message: string } | View;

function textsOf(submission: Submission): RecipeEntry {
  return {
    title: submission.title ?? '',
    ingredients: submission.ingredients ?? '',
    method: submission.method,
  };
}

function fresh(submission: Submission, lost = false): View {
  const texts = textsOf(submission);
  return {
    submission,
    base: texts,
    version: submission.version,
    entry: texts,
    photo: null,
    removePhoto: false,
    blockedUntil: endOfBlock(submission),
    lost,
  };
}

function isDirty(view: View): boolean {
  return (
    view.photo !== null ||
    view.removePhoto ||
    view.entry.title !== view.base.title ||
    view.entry.ingredients !== view.base.ingredients ||
    view.entry.method !== view.base.method
  );
}

/**
 * A newer answer from the server. Untouched text follows it; typed text stays while the entry can
 * still be edited, and is dropped when it cannot.
 */
function merge(view: View, submission: Submission): View {
  if (!submission.editable) {
    return fresh(submission, view.lost || isDirty(view));
  }
  return isDirty(view)
    ? { ...view, submission, blockedUntil: endOfBlock(submission) }
    : fresh(submission);
}

const isView = (load: Load): load is View => !('state' in load);

/** An unfinished recipe: the same form as Add Recipe, prefilled (010 FR-012 to FR-017, FR-024). */
export function InReviewPage() {
  const { id = '' } = useParams();
  // Another entry is another page: nothing typed or loaded carries over.
  return <InReview key={id} id={id} />;
}

function InReview({ id }: { id: string }) {
  const navigate = useNavigate();
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [message, setMessage] = useState<string | null>(null);
  const [saved, setSaved] = useState('');
  const [conflict, setConflict] = useState(false);
  const [retryBusy, setRetryBusy] = useState(false);
  const [pollRound, setPollRound] = useState(0);
  // A 429 or a still-running cooldown after a re-read restarts the countdown with a new key.
  const [countdown, setCountdown] = useState<{ key: number; seconds: number } | null>(null);

  /** Re-reads the entry; `force` replaces whatever is typed. */
  const refresh = useCallback(
    async (force = false) => {
      const outcome = await getSubmission(id);
      if (outcome.ok) {
        const next = outcome.value;
        setLoad((previous) => (!force && isView(previous) ? merge(previous, next) : fresh(next)));
        setMessage(null);
        return next;
      }
      if (outcome.failure.code === 'SUBMISSION_NOT_FOUND') {
        setLoad({ state: 'not-found' });
      } else {
        // Keep showing the last known state; say why it did not update.
        setLoad((previous) =>
          isView(previous) ? previous : { state: 'error', message: outcome.failure.message ?? '' },
        );
        setMessage(outcome.failure.message ?? null);
      }
      return null;
    },
    [id],
  );

  useEffect(() => {
    let cancelled = false;
    void getSubmission(id).then((outcome) => {
      if (cancelled) {
        return;
      }
      if (outcome.ok) {
        setLoad(fresh(outcome.value));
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

  const view = isView(load) ? load : null;
  const submission = view?.submission ?? null;
  const poll = useCallback(() => refresh(), [refresh]);
  usePolling(poll, submission !== null && isOpen(submission.status), pollRound);

  if (submission?.status === 'SAVED' && submission.recipeId !== null) {
    return <Navigate to={`/recipes/${submission.recipeId}`} replace />;
  }

  function change(patch: Partial<View>) {
    setSaved('');
    setLoad((previous) => (isView(previous) ? { ...previous, ...patch } : previous));
  }

  async function reread() {
    const current = await refresh();
    if (current !== null && isOpen(current.status)) {
      setPollRound((value) => value + 1);
    }
  }

  /** What a refused save, retry or delete means for the page; returns what the form should show. */
  async function refused(failure: SubmissionFailure): Promise<SubmissionFailure | null> {
    switch (failure.code) {
      case 'SUBMISSION_VERSION_CONFLICT':
        setConflict(true);
        return null;
      case 'SUBMISSION_ALREADY_SAVED':
        if (failure.recipeId !== undefined) {
          void navigate(`/recipes/${failure.recipeId}`, { replace: true });
          return null;
        }
        await reread();
        return null;
      case 'SUBMISSION_LOCKED':
      case 'SUBMISSION_STATUS_CONFLICT':
      case 'RETRY_LIMIT_REACHED':
        await reread();
        return null;
      case 'ANALYSIS_NOT_CONFIGURED':
      case 'ANALYSIS_PAUSED':
      case 'DAILY_ANALYSIS_LIMIT_REACHED':
        // Something now blocks analysis: the entry says what, and until when if that is known.
        setCountdown(null);
        await reread();
        return null;
      case 'SUBMISSION_NOT_FOUND':
        setLoad({ state: 'not-found' });
        return null;
      default:
        return failure;
    }
  }

  async function save(current: View) {
    setSaved('');
    setMessage(null);
    const outcome = await updateEntry(
      id,
      { ...current.entry, version: current.version, removePhoto: current.removePhoto },
      current.photo,
    );
    if (!outcome.ok) {
      return refused(outcome.failure);
    }
    setLoad(fresh(outcome.value));
    setConflict(false);
    setCountdown(null);
    setSaved(SAVED_MESSAGE);
    setPollRound((value) => value + 1);
    return null;
  }

  async function retry() {
    setRetryBusy(true);
    setMessage(null);
    setSaved('');
    const outcome = await retrySubmission(id);
    setRetryBusy(false);
    if (outcome.ok) {
      setCountdown(null);
      setLoad((previous) =>
        isView(previous) ? merge(previous, outcome.value) : fresh(outcome.value),
      );
      setPollRound((value) => value + 1);
      return;
    }
    if (outcome.failure.code === 'RETRY_NOT_YET_AVAILABLE') {
      const seconds = outcome.failure.retryAfterSeconds ?? 1;
      setCountdown((previous) => ({ key: (previous?.key ?? 0) + 1, seconds }));
      return;
    }
    const shown = await refused(outcome.failure);
    setMessage(shown?.message ?? null);
  }

  async function countdownElapsed() {
    const current = await refresh();
    const seconds = current?.retry?.availableInSeconds ?? 0;
    if (current?.retry?.allowed === true) {
      setCountdown(null);
    } else if (current?.status === 'FAILED' && seconds > 0) {
      setCountdown((previous) => ({ key: (previous?.key ?? 0) + 1, seconds }));
    }
  }

  async function reload() {
    setConflict(false);
    await refresh(true);
  }

  const title = submission?.title ?? 'Recipe in review';
  const myRecipes = (
    <p>
      <Link className="nav-link back-link" to="/">
        <Icon name="chevron" />
        My Recipes
      </Link>
    </p>
  );

  return (
    <PageShell title={title}>
      {'state' in load && load.state === 'loading' && (
        <p className="loading-line" role="status">
          Loading…
        </p>
      )}
      {'state' in load && load.state === 'not-found' && (
        <EmptyState icon="alert" tone="error" action={myRecipes}>
          <p>This recipe could not be found.</p>
        </EmptyState>
      )}
      {'state' in load && load.state === 'error' && (
        <p className="notice notice--warning">{load.message}</p>
      )}
      {view !== null && (
        <div className="stack">
          {message !== null && <p className="notice notice--warning">{message}</p>}
          <StatusLine view={view} />
          {conflict && (
            <div className="stack">
              <p className="notice notice--warning" role="alert">
                {CONFLICT_MESSAGE}
              </p>
              <div className="form__actions">
                <button
                  type="button"
                  className="button button--secondary"
                  onClick={() => void reload()}
                >
                  Reload
                </button>
              </div>
            </div>
          )}
          <p className={saved === '' ? 'visually-hidden' : 'confirmation'} role="status">
            {saved}
          </p>
          <RecipeEntryForm
            entry={view.entry}
            onChange={(entry) => {
              change({ entry });
            }}
            photo={view.photo}
            onPhotoChange={(photo) => {
              change({ photo });
            }}
            currentPhoto={view.submission.photo}
            removePhoto={view.removePhoto}
            onRemovePhotoChange={(removePhoto) => {
              change({ removePhoto });
            }}
            readOnly={!view.submission.editable}
            onSubmit={() => save(view)}
            submitLabel="Save changes"
            busyLabel="Saving…"
          >
            <EntryActions
              submission={view.submission}
              retryBusy={retryBusy}
              countdown={countdown}
              onRetry={() => void retry()}
              onCountdownElapsed={() => void countdownElapsed()}
              onDeleted={() => void navigate('/', { state: { flash: DELETED_MESSAGE } })}
              onDeleteRefused={(failure) => void refused(failure)}
            />
          </RecipeEntryForm>
          {myRecipes}
        </div>
      )}
    </PageShell>
  );
}

/** One polite live region for every status change (FR-024, NFR-A11Y-01). */
function StatusLine({ view }: { view: View }) {
  const { submission, lost, blockedUntil } = view;
  const { status } = submission;
  let text: string;
  if (status === 'PENDING_ANALYSIS') {
    text = STATUS_TEXT.waiting;
  } else if (status === 'PROCESSING') {
    text = lost ? `${STATUS_TEXT.reviewing} ${STATUS_TEXT.lost}` : STATUS_TEXT.reviewing;
  } else if (limitText(submission, blockedUntil) !== null) {
    text = limitText(submission, blockedUntil) ?? '';
  } else if (submission.lockReason === 'RETRY_LIMIT_REACHED') {
    text = STATUS_TEXT.limit;
  } else if (submission.failure?.kind === 'DAILY_LIMIT_REACHED') {
    text = STATUS_TEXT.dailyNow;
  } else {
    text = [
      STATUS_TEXT.failed,
      submission.failure?.kind === 'ANALYSER_UNAVAILABLE' ? STATUS_TEXT.unavailable : null,
      STATUS_TEXT.fix,
    ]
      .filter((part) => part !== null)
      .join(' ');
  }
  const open = isOpen(status);
  return (
    <div className={open ? 'status-banner' : 'status-banner status-banner--attention'}>
      <StateBadge state={open ? 'IN_REVIEW' : 'NEEDS_ATTENTION'} />
      <div role="status" aria-live="polite" className="status-line">
        {open && <span className="progress-indicator" aria-hidden="true" />}
        <span>{text}</span>
      </div>
    </div>
  );
}

/** Retry and Delete, beside Save changes. Nothing can be done while the AI is reviewing. */
function EntryActions({
  submission,
  retryBusy,
  countdown,
  onRetry,
  onCountdownElapsed,
  onDeleted,
  onDeleteRefused,
}: {
  submission: Submission;
  retryBusy: boolean;
  countdown: { key: number; seconds: number } | null;
  onRetry: () => void;
  onCountdownElapsed: () => void;
  onDeleted: () => void;
  onDeleteRefused: (failure: SubmissionFailure) => void;
}) {
  if (submission.status === 'PROCESSING') {
    return null;
  }
  const retry = submission.retry;
  const canRetry = retry !== null && retry.availableInSeconds !== null;
  const seconds = countdown?.seconds ?? retry?.availableInSeconds ?? 0;
  const coolingDown = countdown !== null ? seconds > 0 : retry !== null && !retry.allowed;

  return (
    <>
      {canRetry && (
        <button
          type="button"
          className="button button--secondary"
          disabled={retryBusy || coolingDown}
          onClick={onRetry}
        >
          {retryBusy ? 'Retrying…' : 'Retry'}
        </button>
      )}
      <DeleteEntryDialog
        entryId={submission.id}
        onDeleted={onDeleted}
        onRefused={onDeleteRefused}
      />
      {retry !== null && (
        <p className="entry-actions__note">
          Retries used: {String(retry.retriesUsed)} of {String(retry.maxRetries)}
        </p>
      )}
      {canRetry && retry.blockedBy !== 'BUDGET' && (
        <RetryCountdown
          key={`${submission.statusChangedAt}-${String(retry.blockedBy)}-${String(countdown?.key ?? 0)}`}
          seconds={seconds}
          onElapsed={onCountdownElapsed}
          quiet={retry.blockedBy === 'DAILY_LIMIT'}
        />
      )}
    </>
  );
}
