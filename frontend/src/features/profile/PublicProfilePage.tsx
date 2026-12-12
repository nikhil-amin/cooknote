import { useParams } from 'react-router';
import { isUsername } from './fromProfile';
import { ProfileNotFound } from './ProfileNotFound';
import { ProfileView } from './ProfileView';

/** `/cooks/:username`, open to everyone (007 FR-001). */
export function PublicProfilePage() {
  const { username = '' } = useParams();
  return isUsername(username) ? <ProfileView username={username} /> : <ProfileNotFound />;
}
