import { Link, NavLink, useLocation } from 'react-router';
import './AppNav.css';

/**
 * The signed-in navigation (FR-NAV-01, 004 FR-021): a bottom bar on phones, a top bar on wider
 * screens. Profile (007 FR-014) also stands for the account screens reached from it.
 */
export function AppNav() {
  const { pathname } = useLocation();
  const inProfile =
    pathname === '/profile' || pathname === '/account' || pathname.startsWith('/account/');

  return (
    <nav className="app-nav" aria-label="Main">
      <ul className="app-nav__list">
        <li>
          <NavLink className="app-nav__link" to="/" end>
            <span className="app-nav__icon" aria-hidden="true">
              ☰
            </span>
            My Recipes
          </NavLink>
        </li>
        <li>
          <NavLink className="app-nav__link" to="/explore">
            <span className="app-nav__icon" aria-hidden="true">
              ⌕
            </span>
            Explore
          </NavLink>
        </li>
        <li>
          <NavLink className="app-nav__link" to="/saved">
            <span className="app-nav__icon" aria-hidden="true">
              ★
            </span>
            Saved
          </NavLink>
        </li>
        <li>
          <NavLink className="app-nav__link app-nav__link--primary" to="/recipes/new">
            <span className="app-nav__icon" aria-hidden="true">
              +
            </span>
            Add Recipe
          </NavLink>
        </li>
        <li>
          <Link
            className="app-nav__link"
            to="/profile"
            aria-current={inProfile ? 'page' : undefined}
          >
            <span className="app-nav__icon" aria-hidden="true">
              ☺
            </span>
            Profile
          </Link>
        </li>
      </ul>
    </nav>
  );
}
