/**
 * Warm Cookbook pairs, all above 4.5:1 (007 research R9). The border keeps the pale pair's edge
 * visible on the ivory page.
 */
export const AVATAR_PAIRS = [
  { background: '#dde7d9', text: '#244c3b', border: '#244c3b' },
  { background: '#244c3b', text: '#f8f6ef', border: '#244c3b' },
  { background: '#343a35', text: '#f8f6ef', border: '#343a35' },
] as const;

/** The same username, in any letter case, always gets the same pair. */
export function avatarColours(username: string) {
  let sum = 0;
  for (const character of username.toLowerCase()) {
    sum += character.charCodeAt(0);
  }
  return AVATAR_PAIRS[sum % AVATAR_PAIRS.length] ?? AVATAR_PAIRS[0];
}
