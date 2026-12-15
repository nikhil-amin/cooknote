import { avatarColours } from './avatarColours';
import './profile.css';

/**
 * The username's first character on a colour of its own. Decorative: the username is
 * always given in text beside it.
 */
export function Avatar({ username }: { username: string }) {
  const { background, text, border } = avatarColours(username);
  return (
    <span
      className="avatar"
      aria-hidden="true"
      style={{ backgroundColor: background, color: text, borderColor: border }}
    >
      {username.charAt(0).toUpperCase()}
    </span>
  );
}
