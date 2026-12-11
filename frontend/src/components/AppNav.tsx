import { NavLink } from 'react-router';
import './AppNav.css';

/**
 * The signed-in navigation (FR-NAV-01, 004 FR-021): a bottom bar on phones, a top bar on wider
 * screens. Saved and Profile arrive with their own features.
 */
export function AppNav() {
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
          <NavLink className="app-nav__link app-nav__link--primary" to="/recipes/new">
            <span className="app-nav__icon" aria-hidden="true">
              +
            </span>
            Add Recipe
          </NavLink>
        </li>
        <li>
          <NavLink className="app-nav__link" to="/account">
            <span className="app-nav__icon" aria-hidden="true">
              ☺
            </span>
            Account
          </NavLink>
        </li>
      </ul>
    </nav>
  );
}
