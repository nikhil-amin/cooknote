import { describe, expect, it } from 'vitest';
import { splitForSpeech } from './useReadAloud';

describe('splitForSpeech', () => {
  it('keeps a short step in one piece', () => {
    expect(splitForSpeech('Heat the oil. Add the cumin.')).toEqual([
      'Heat the oil. Add the cumin.',
    ]);
  });

  it('splits a long step after sentences, each piece short enough for Chrome', () => {
    const sentence =
      'Stir the onions slowly over a low flame until they turn a deep golden brown. ';
    const pieces = splitForSpeech(sentence.repeat(6));

    expect(pieces.length).toBeGreaterThan(1);
    for (const piece of pieces) {
      expect(piece.length).toBeLessThanOrEqual(180);
      expect(piece).toMatch(/\.$/);
    }
    expect(pieces.join(' ')).toBe(sentence.repeat(6).trim());
  });

  it('keeps one very long sentence whole rather than cutting a word', () => {
    const long = `${'mix '.repeat(60)}well`;
    expect(splitForSpeech(long)).toEqual([long]);
  });
});
