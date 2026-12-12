import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { Avatar } from './Avatar';
import { AVATAR_PAIRS, avatarColours } from './avatarColours';

function show(username: string) {
  const { container } = render(<Avatar username={username} />);
  return container.firstElementChild as HTMLElement;
}

/** WCAG relative luminance of a `#rrggbb` colour. */
function luminance(colour: string) {
  const [r, g, b] = [1, 3, 5].map((start) => {
    const channel = parseInt(colour.slice(start, start + 2), 16) / 255;
    return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  }) as [number, number, number];
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

describe('Avatar', () => {
  it.each([
    ['asha', 'A'],
    ['Ravi_k', 'R'],
    ['7spice', '7'],
    ['_chef', '_'],
  ])('shows the first character of %s as %s', (username, character) => {
    expect(show(username)).toHaveTextContent(character);
  });

  it('is hidden from assistive technology, as the username is given in text', () => {
    expect(show('asha')).toHaveAttribute('aria-hidden', 'true');
  });

  it('gives the same username the same colours, whatever its letter case', () => {
    expect(avatarColours('asha_k')).toBe(avatarColours('asha_k'));
    expect(avatarColours('ASHA_K')).toBe(avatarColours('asha_k'));
  });

  it('uses all three colour pairs', () => {
    const used = new Set(['aaa', 'aab', 'aac'].map((name) => avatarColours(name)));

    expect(used.size).toBe(3);
  });

  it.each(AVATAR_PAIRS)('has enough contrast on $background', ({ background, text }) => {
    const [light, dark] = [luminance(background), luminance(text)].sort((a, b) => b - a) as [
      number,
      number,
    ];

    expect((light + 0.05) / (dark + 0.05)).toBeGreaterThanOrEqual(4.5);
  });
});
