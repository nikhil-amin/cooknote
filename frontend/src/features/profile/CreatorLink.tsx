import { Link } from 'react-router';
import './profile.css';

/** "by {username}", linking to the creator's profile (007 FR-009, research R12). */
export function CreatorLink({ username }: { username: string }) {
  return (
    <>
      by{' '}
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
