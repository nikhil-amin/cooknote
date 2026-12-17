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
export function useReadAloud(steps: readonly string[]) {
  const [reading, setReading] = useState(false);
  const [current, setCurrent] = useState<number | null>(null);
  // Each start gets its own number, so late events from a cancelled reading are ignored.
  const run = useRef(0);

  useEffect(
    () => () => {
      run.current += 1;
      if (canReadAloud()) {
        window.speechSynthesis.cancel();
      }
    },
    [],
  );

  function finish(id: number) {
    if (run.current === id) {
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
    steps.forEach((text, index) => {
      const utterance = new window.SpeechSynthesisUtterance(`Step ${String(index + 1)}. ${text}`);
      utterance.onstart = () => {
        if (run.current === id) {
          setCurrent(index);
        }
      };
      utterance.onerror = () => {
        finish(id);
      };
      if (index === steps.length - 1) {
        utterance.onend = () => {
          finish(id);
        };
      }
      window.speechSynthesis.speak(utterance);
    });
  }

  function stop() {
    run.current += 1;
    if (canReadAloud()) {
      window.speechSynthesis.cancel();
    }
    setReading(false);
    setCurrent(null);
  }

  return { reading, current, start, stop };
}
