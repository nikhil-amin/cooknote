import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { useAuth } from '../auth/useAuth';
import { useLogOut } from '../features/account/useLogOut';
import { BrandMark } from './BrandMark';
import { skipToContent } from './skipToContent';
import './PublicLayout.css';

/**
 * The frame of the open screens for a visitor: skip link, a top bar with Explore,
 * Log in and Register, then the page. Logging in brings the visitor back here. A signed-in
 * administrator gets the same frame with "Admin area" and "Log out" instead.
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
        <div className="public-header__inner">
          <Link className="public-header__brand wordmark" to="/explore">
            <BrandMark />
            CookNote
          </Link>
          <nav aria-label="Main">
            <ul className="public-header__links">
              <li>
                <NavLink className="public-header__link" to="/explore">
                  Explore
                </NavLink>
              </li>
              {isAdmin ? (
                <AdminItems />
              ) : (
                <>
                  <li>
                    <Link className="public-header__link" to={`/login?${returnTo.toString()}`}>
                      Log in
                    </Link>
                  </li>
                  <li>
                    <Link className="button button--primary button-link" to="/register">
                      Register
                    </Link>
                  </li>
                </>
              )}
            </ul>
          </nav>
        </div>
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
        <Link className="public-header__link" to="/admin">
          Admin area
        </Link>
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
        {logoutMessage !== null && (
          <p className="notice notice--warning public-header__error" role="alert">
            {logoutMessage}
          </p>
        )}
      </li>
    </>
  );
}
