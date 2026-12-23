import { Link, NavLink, useLocation } from 'react-router';
import { BrandMark } from './BrandMark';
import { Icon, type IconName } from './icons/Icon';
import './AppNav.css';

function Destination({
  to,
  icon,
  label,
  end,
}: {
  to: string;
  icon: IconName;
  label: string;
  end?: boolean;
}) {
  return (
    <li className="app-nav__item">
      <NavLink className="app-nav__link" to={to} end={end}>
        <Icon name={icon} />
        <span className="app-nav__label">{label}</span>
      </NavLink>
    </li>
  );
}

/**
 * The signed-in navigation: a bottom tab bar on phones with Add Recipe
 * as the raised centre action (not a destination), and a sticky top bar from 48 rem with the
 * wordmark, the four destinations and an Add Recipe button. Profile also stands for
 * the account screens reached from it.
 */
export function AppNav() {
  const { pathname } = useLocation();
  const inProfile =
    pathname === '/profile' || pathname === '/account' || pathname.startsWith('/account/');

  return (
    <header className="app-bar">
      <div className="app-bar__inner">
        {/* The logo and wordmark of the desktop bar; pages name the app again on phones. */}
        <span className="app-bar__brand wordmark" aria-hidden="true">
          <BrandMark />
          CookNote
        </span>
        <nav className="app-nav" aria-label="Main">
          <ul className="app-nav__list">
            <Destination to="/" icon="book" label="My Recipes" end />
            <Destination to="/explore" icon="compass" label="Explore" />
            <li className="app-nav__item app-nav__item--add">
              <NavLink className="app-nav__link app-nav__link--primary" to="/recipes/new">
                <span className="app-nav__add-mark">
                  <Icon name="plus" />
                </span>
                <span className="app-nav__label">Add Recipe</span>
              </NavLink>
            </li>
            <Destination to="/saved" icon="bookmark" label="Saved" />
            <li className="app-nav__item">
              <Link
                className="app-nav__link"
                to="/profile"
                aria-current={inProfile ? 'page' : undefined}
              >
                <Icon name="person" />
                <span className="app-nav__label">Profile</span>
              </Link>
            </li>
          </ul>
        </nav>
      </div>
    </header>
  );
}
