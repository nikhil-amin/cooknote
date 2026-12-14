import { useCallback, useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { EmptyState } from '../../components/EmptyState';
import { PageShell } from '../../components/PageShell';
import { StateBadge } from '../../components/StateBadge';
import { useNavigationNotice } from '../../components/useNavigationNotice';
import { type AdminFigures, getDashboard } from './adminApi';
import './admin.css';

type Load = { state: 'loading' } | { state: 'error' } | { state: 'loaded'; figures: AdminFigures };

/** The current figures (009 FR-010; contracts/ui-screens.md "Admin dashboard"). */
export function AdminDashboardPage() {
  const [load, setLoad] = useState<Load>({ state: 'loading' });
  const [busy, setBusy] = useState(false);
  const [announcement, setAnnouncement] = useState('');
  // Set by the change password page when it sends the administrator back here.
  const flash = useNavigationNotice('flash');
  const mounted = useRef(true);

  const read = useCallback(async (): Promise<boolean> => {
    const outcome = await getDashboard();
    if (mounted.current) {
      setLoad(outcome.ok ? { state: 'loaded', figures: outcome.value } : { state: 'error' });
    }
    return outcome.ok;
  }, []);

  useEffect(() => {
    mounted.current = true;
    void read();
    return () => {
      mounted.current = false;
    };
  }, [read]);

  async function refresh() {
    if (busy) {
      return;
    }
    setBusy(true);
    setAnnouncement('');
    if (await read()) {
      setAnnouncement('Figures updated');
    }
    setBusy(false);
  }

  function tryAgain() {
    setLoad({ state: 'loading' });
    void read();
  }

  return (
    <PageShell title="Dashboard" documentTitle="Admin dashboard" wide>
      <div className="stack">
        {typeof flash === 'string' && (
          <p className="confirmation" role="status">
            {flash}
          </p>
        )}
        {load.state === 'loading' && (
          <p className="loading-line" role="status">
            Loading figures…
          </p>
        )}
        {load.state === 'error' && (
          <EmptyState
            icon="alert"
            tone="error"
            action={
              <button type="button" className="button button--secondary" onClick={tryAgain}>
                Try again
              </button>
            }
          >
            <p role="alert">We couldn’t load the figures.</p>
          </EmptyState>
        )}
        {load.state === 'loaded' && (
          <>
            <Figures figures={load.figures} />
            <div className="form__actions">
              {/* aria-disabled, not disabled, so focus stays here while loading. */}
              <button
                type="button"
                className="button button--secondary"
                aria-disabled={busy ? true : undefined}
                onClick={() => void refresh()}
              >
                Refresh
              </button>
            </div>
          </>
        )}
        <p className="admin-announcement" aria-live="polite">
          {announcement}
        </p>
      </div>
    </PageShell>
  );
}

function Figures({ figures }: { figures: AdminFigures }) {
  return (
    <dl className="admin-figures">
      <div className="admin-figures__tile">
        <dt>Total users</dt>
        <dd>
          <span className="admin-figures__value">{figures.totalUsers}</span>
        </dd>
      </div>
      <div className="admin-figures__tile">
        <dt>Total recipes</dt>
        <dd>
          <span className="admin-figures__value">{figures.totalRecipes}</span>
        </dd>
      </div>
      <div className="admin-figures__tile">
        <dt>Pending submissions (waiting or in progress)</dt>
        <dd>
          <span className="admin-figures__value">{figures.pendingSubmissions}</span>
          <Link className="nav-link" to="/admin/submissions?status=PENDING_ANALYSIS">
            View waiting and in-progress submissions
          </Link>
        </dd>
      </div>
      <div className="admin-figures__tile">
        <dt>Failed submissions</dt>
        <dd>
          <span className="admin-figures__value">{figures.failedSubmissions}</span>
          <Link className="nav-link" to="/admin/submissions?status=FAILED">
            View failed submissions
          </Link>
        </dd>
      </div>
      <div className="admin-figures__tile admin-figures__tile--wide">
        <dt>AI usage this month</dt>
        <dd>
          {!figures.ai.configured && (
            <span>AI analysis is not set up. Entries wait until a provider is configured.</span>
          )}
          <span className="admin-figures__value">
            {`US$${figures.ai.monthSpendUsd} of US$${figures.ai.monthBudgetUsd}`}
          </span>
          <span>{`${String(figures.ai.monthLiveAttempts)} AI reviews`}</span>
          {figures.ai.budgetReached && (
            <>
              <StateBadge state="BUDGET_REACHED" />
              <span>New AI reviews are paused until next month or until the budget is raised.</span>
            </>
          )}
        </dd>
      </div>
    </dl>
  );
}
