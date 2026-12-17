import { Link } from 'react-router';
import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import { SimmerPot } from '../../components/SimmerPot';
import { StateBadge } from '../../components/StateBadge';
import type { SubmissionSummary } from '../submissions/submissionsApi';

/**
 * One unfinished entry as an "unsealed" packet: dashed while in review, solid with the error
 * colour when it needs attention, and its state always in words and an icon. While in review a
 * small pot simmers beside the title. The whole packet is one link.
 */
export function EntryCard({ entry }: { entry: SubmissionSummary }) {
  const failed = entry.status === 'FAILED';
  return (
    <li className={failed ? 'entry-card entry-card--attention' : 'entry-card'}>
      <Link className="entry-card__link" to={`/in-review/${entry.id}`}>
        <span className="entry-card__text">
          {/* One row, so the pot sits beside the title instead of on a row of its own. */}
          <span className="entry-card__heading">
            {!failed && <SimmerPot />}
            <span className="entry-card__title">{entry.title}</span>
          </span>
          <StateBadge state={failed ? 'NEEDS_ATTENTION' : 'IN_REVIEW'} />
        </span>
        {entry.photo !== null && (
          <span className="entry-card__thumb">
            <PhotoThumbnail photo={entry.photo} seed={entry.id} />
          </span>
        )}
      </Link>
    </li>
  );
}
