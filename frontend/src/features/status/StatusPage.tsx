import { Icon } from '../../components/icons/Icon';
import { type SystemStatus, useSystemStatus } from './useSystemStatus';
import './StatusPage.css';

export function StatusPage() {
  const state = useSystemStatus();

  return (
    <main className="status-page">
      <header className="status-page__header">
        <h1 className="wordmark status-page__wordmark">CookNote</h1>
        <p className="status-page__tagline">Your recipes, your way.</p>
      </header>

      <section className="status-card" aria-labelledby="status-heading">
        <h2 id="status-heading">System status</h2>
        <div className="status-card__body" aria-live="polite">
          {state.kind === 'loading' && <p className="loading-line">Checking status…</p>}
          {state.kind === 'unreachable' && <UnreachableMessage />}
          {state.kind === 'reported' && <ReportedStatus status={state.status} />}
        </div>
      </section>
    </main>
  );
}

function ReportedStatus({ status }: { status: SystemStatus }) {
  const healthy = status.status === 'UP';
  return (
    <>
      <p className={healthy ? 'status-summary' : 'status-summary status-summary--degraded'}>
        {healthy ? 'All systems are running.' : 'Some services are unavailable.'}
      </p>
      <ul className="status-list">
        <StatusRow
          up={status.components.backend === 'UP'}
          upText="Backend: running"
          downText="Backend: unavailable"
        />
        <StatusRow
          up={status.components.database === 'UP'}
          upText="Database: connected"
          downText="Database: unavailable"
        />
      </ul>
      <p className="status-checked">
        Last checked: <time dateTime={status.checkedAt}>{formatTime(status.checkedAt)}</time>
      </p>
    </>
  );
}

function StatusRow({ up, upText, downText }: { up: boolean; upText: string; downText: string }) {
  return (
    <li className={up ? 'status-row' : 'status-row status-row--down'}>
      <span className="status-row__icon">
        <Icon name={up ? 'check' : 'close'} />
      </span>
      <span>{up ? upText : downText}</span>
    </li>
  );
}

function UnreachableMessage() {
  return (
    <div className="status-unreachable">
      <p className="status-summary status-summary--degraded">
        <span className="status-row__icon">
          <Icon name="close" />
        </span>{' '}
        Backend unreachable
      </p>
      <p>CookNote can’t reach its server right now. We’ll keep trying every few seconds.</p>
    </div>
  );
}

function formatTime(iso: string): string {
  const date = new Date(iso);
  return Number.isNaN(date.getTime()) ? iso : date.toLocaleTimeString();
}
