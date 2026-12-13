import { Link } from 'react-router';
import './profile.css';

/**
 * "by {username}", linking to the creator's profile (007 FR-009, research R12). `withBy={false}`
 * leaves out the word where a label already says it (011 packet strip).
 */
export function CreatorLink({ username, withBy = true }: { username: string; withBy?: boolean }) {
  return (
    <>
      {withBy && <>by </>}
      <Link
        className="nav-link creator-link"
        to={`/cooks/${encodeURIComponent(username)}`}
        aria-label={`${username}, view profile`}
      >
        {username}
      </Link>
    </>
  );
}
