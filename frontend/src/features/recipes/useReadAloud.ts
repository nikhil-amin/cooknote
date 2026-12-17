import { useEffect, useRef, useState } from 'react';

/** Whether this browser can speak (the Web Speech API's speech synthesis). */
export function canReadAloud(): boolean {
  return (
    typeof window !== 'undefined' &&
    'speechSynthesis' in window &&
    typeof window.SpeechSynthesisUtterance === 'function'
  );
}

/**
 * Reads the steps aloud one after another with the browser's own voice, so a cook with messy
 * hands can listen instead of scrolling. Nothing leaves the device and no AI is involved: it is
 * the speech synthesis built into the browser. `current` is the step being read (for the
 * highlight), or null. Reading stops when the page goes away.
 */
/**
 * Chrome's own voices tend to stop by themselves partway through an utterance longer than about
 * 15 seconds, so a long step is read as a few shorter pieces, split after a sentence where
 * possible. Each piece remembers its step, for the highlight.
 */
const MAX_PIECE_CHARACTERS = 180;

/** Splits one step's text into pieces short enough to read without Chrome cutting them off. */
export function splitForSpeech(text: string): string[] {
  const sentences = text.match(/[^.!?]+[.!?]*\s*/g) ?? [text];
  const pieces: string[] = [];
  let piece = '';
  for (const sentence of sentences) {
    if (piece !== '' && piece.length + sentence.length > MAX_PIECE_CHARACTERS) {
      pieces.push(piece.trim());
      piece = '';
    }
    piece += sentence;
  }
  if (piece.trim() !== '') {
    pieces.push(piece.trim());
  }
  return pieces;
}

/**
 * Reads the steps aloud one after another with the browser's own voice, so a cook with messy
 * hands can listen instead of scrolling. Nothing leaves the device and no AI is involved: it is
 * the speech synthesis built into the browser. `current` is the step being read (for the
 * highlight), or null. Reading stops when the page goes away.
 */
export function useReadAloud(steps: readonly string[]) {
  const [reading, setReading] = useState(false);
  const [current, setCurrent] = useState<number | null>(null);
  // Each start gets its own number, so late events from a cancelled reading are ignored.
  const run = useRef(0);
  // Chrome can garbage-collect an utterance that nothing in JavaScript still holds, and then its
  // onend never fires and the button stays on "Stop reading". Holding them here keeps them alive
  // until the reading ends.
  const utterances = useRef<SpeechSynthesisUtterance[]>([]);

  useEffect(
    () => () => {
      run.current += 1;
      utterances.current = [];
      if (canReadAloud()) {
        window.speechSynthesis.cancel();
      }
    },
    [],
  );

  function finish(id: number) {
    if (run.current === id) {
      utterances.current = [];
      setReading(false);
      setCurrent(null);
    }
  }

  function start() {
    if (!canReadAloud() || steps.length === 0) {
      return;
    }
    run.current += 1;
    const id = run.current;
    window.speechSynthesis.cancel();
    setReading(true);
    // "Step N." stays with the first piece of its step, so it is never read on its own.
    const queue = steps.flatMap((text, index) =>
      splitForSpeech(text).map((piece, part) => ({
        piece: part === 0 ? `Step ${String(index + 1)}. ${piece}` : piece,
        index,
      })),
    );
    utterances.current = queue.map(({ piece, index }, position) => {
      const utterance = new window.SpeechSynthesisUtterance(piece);
      utterance.onstart = () => {
        if (run.current === id) {
          setCurrent(index);
        }
      };
      utterance.onerror = () => {
        finish(id);
      };
      if (position === queue.length - 1) {
        utterance.onend = () => {
          finish(id);
        };
      }
      return utterance;
    });
    for (const utterance of utterances.current) {
      window.speechSynthesis.speak(utterance);
    }
  }

  function stop() {
    run.current += 1;
    utterances.current = [];
    if (canReadAloud()) {
      window.speechSynthesis.cancel();
    }
    setReading(false);
    setCurrent(null);
  }

  return { reading, current, start, stop };
}
