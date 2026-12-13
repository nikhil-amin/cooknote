import { Link } from 'react-router';
import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import type { SubmissionSummary } from '../submissions/submissionsApi';

/** One unfinished entry: its state in words and an icon, never colour alone (NFR-A11Y-01). */
export function EntryCard({ entry }: { entry: SubmissionSummary }) {
  const failed = entry.status === 'FAILED';
  return (
    <li className="entry-card">
      <Link className="entry-card__link" to={`/in-review/${entry.id}`}>
        <PhotoThumbnail photo={entry.photo} />
        <span className="entry-card__title">{entry.title}</span>
        <span className={failed ? 'entry-chip entry-chip--failed' : 'entry-chip'}>
          <span aria-hidden="true">{failed ? '!' : '…'}</span>
          {failed ? 'Needs attention' : 'In review'}
        </span>
      </Link>
    </li>
  );
}
