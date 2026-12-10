import { Link } from 'react-router';

/** SUBMISSION_NOT_FOUND: unknown, malformed or someone else's submission (FR-026). */
export function SubmissionNotFound() {
  return (
    <div className="stack">
      <p className="notice notice--warning">This submission could not be found.</p>
      <p>
        <Link className="nav-link" to="/submissions">
          Pending AI submissions
        </Link>
      </p>
    </div>
  );
}

/** The original text exactly as stored (FR-003, FR-014). */
export function OriginalText({ text, collapsible }: { text: string; collapsible: boolean }) {
  if (!collapsible) {
    return (
      <section aria-labelledby="original-text-title">
        <h2 id="original-text-title">Your original text</h2>
        <pre className="original-text">{text}</pre>
      </section>
    );
  }
  return (
    <details className="disclosure">
      <summary>Your original text</summary>
      <pre className="original-text">{text}</pre>
    </details>
  );
}
