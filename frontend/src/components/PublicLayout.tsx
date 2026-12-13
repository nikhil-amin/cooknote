import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { useAuth } from '../auth/useAuth';
import { useLogOut } from '../features/account/useLogOut';
import { skipToContent } from './skipToContent';
import './AppNav.css';
import './PublicLayout.css';

/**
 * The frame of the open screens for a visitor (005 FR-025): skip link, a top bar with Explore,
 * Log in and Register, then the page. Logging in brings the visitor back here. A signed-in
 * administrator gets the same frame with "Admin area" and "Log out" instead (009 research R4).
 */
export function PublicLayout() {
  const { pathname, search } = useLocation();
  const returnTo = new URLSearchParams({ returnTo: pathname + search });
  const isAdmin = useAuth().role === 'ADMIN';

  return (
    <div className="public-shell">
      <a className="skip-link" href="#main" onClick={skipToContent}>
        Skip to content
      </a>
      <header className="public-header">
        <Link className="public-header__brand" to="/explore">
          CookNote
        </Link>
        <nav aria-label="Main">
          <ul className="public-header__links">
            <li>
              <NavLink className="app-nav__link" to="/explore">
                Explore
              </NavLink>
            </li>
            {isAdmin ? (
              <AdminItems />
            ) : (
              <>
                <li>
                  <Link className="app-nav__link" to={`/login?${returnTo.toString()}`}>
                    Log in
                  </Link>
                </li>
                <li>
                  <Link className="app-nav__link app-nav__link--primary" to="/register">
                    Register
                  </Link>
                </li>
              </>
            )}
          </ul>
        </nav>
      </header>
      <Outlet />
    </div>
  );
}

function AdminItems() {
  const { logOut, loggingOut, logoutMessage } = useLogOut();

  return (
    <>
      <li>
        <Link className="app-nav__link" to="/admin">
          Admin area
        </Link>
      </li>
      <li>
        <button
          type="button"
          className="button"
          disabled={loggingOut}
          onClick={() => void logOut()}
        >
          {loggingOut ? 'Logging out…' : 'Log out'}
        </button>
        {logoutMessage !== null && <p role="alert">{logoutMessage}</p>}
      </li>
    </>
  );
}
