import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { skipToContent } from './skipToContent';
import './AppNav.css';
import './PublicLayout.css';

/**
 * The frame of the open screens for a visitor (005 FR-025): skip link, a top bar with Explore,
 * Log in and Register, then the page. Logging in brings the visitor back here.
 */
export function PublicLayout() {
  const { pathname, search } = useLocation();
  const returnTo = new URLSearchParams({ returnTo: pathname + search });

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
          </ul>
        </nav>
      </header>
      <Outlet />
    </div>
  );
}
