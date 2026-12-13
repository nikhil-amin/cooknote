import { Link } from 'react-router';
import { Icon } from '../../components/icons/Icon';
import { useAuth } from '../../auth/useAuth';
import { useLogOut } from '../account/useLogOut';
import { ProfileView } from './ProfileView';

/**
 * The signed-in user's own profile, exactly as others see it, with the way to the account (007
 * FR-013, research R11).
 */
export function PersonalProfilePage() {
  const { username } = useAuth();
  const { logOut, loggingOut, logoutMessage } = useLogOut();

  return (
    <ProfileView
      username={username ?? ''}
      pageTitle="Your profile"
      emptyText="You haven’t published any recipes yet."
    >
      <ul className="row-group profile-settings">
        <li>
          <Link className="row-group__item" to="/account">
            Account settings
            <Icon name="chevron" />
          </Link>
        </li>
      </ul>
      {logoutMessage !== null && (
        <p className="notice notice--warning" role="status">
          {logoutMessage}
        </p>
      )}
      <div className="form__actions">
        <button
          type="button"
          className="button button--secondary"
          disabled={loggingOut}
          onClick={() => void logOut()}
        >
          <Icon name="logout" />
          {loggingOut ? 'Logging out…' : 'Log out'}
        </button>
      </div>
    </ProfileView>
  );
}
