import { NavLink, Outlet } from 'react-router';
import { useAuth } from '../../auth/useAuth';
import { skipToContent } from '../../components/skipToContent';
import { useLogOut } from '../account/useLogOut';
import '../../components/AppNav.css';
import './admin.css';

/**
 * The frame of every admin screen: skip link, header with the administrator's name and the admin
 * navigation, then the page (009 contracts/ui-screens.md "AdminLayout").
 */
export function AdminLayout() {
  const { username } = useAuth();
  const { logOut, loggingOut, logoutMessage } = useLogOut();

  return (
    <div className="admin-shell">
      <a className="skip-link" href="#main" onClick={skipToContent}>
        Skip to content
      </a>
      <header className="admin-header">
        <p className="admin-header__brand">CookNote admin</p>
        <p className="admin-header__user">Signed in as {username}</p>
        <nav className="admin-header__nav" aria-label="Admin">
          <ul className="admin-header__links">
            <li>
              <NavLink className="app-nav__link" to="/admin" end>
                Dashboard
              </NavLink>
            </li>
            <li>
              <NavLink className="app-nav__link" to="/admin/submissions?status=FAILED">
                AI analysis
              </NavLink>
            </li>
            <li>
              <NavLink className="app-nav__link" to="/admin/password">
                Change password
              </NavLink>
            </li>
            <li>
              <button
                type="button"
                className="button button--secondary"
                disabled={loggingOut}
                onClick={() => void logOut()}
              >
                {loggingOut ? 'Logging out…' : 'Log out'}
              </button>
            </li>
          </ul>
        </nav>
      </header>
      {logoutMessage !== null && (
        <p className="form-summary" role="status">
          {logoutMessage}
        </p>
      )}
      <Outlet />
    </div>
  );
}
