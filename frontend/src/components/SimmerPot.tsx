/**
 * A small pot on the boil: bubbles rise and the lid rattles now and then. It sits beside an entry
 * that is still being read, as a picture of "cooking" (decision 0025). Decorative only: the
 * entry's state is always given in words by its badge. All motion stops under reduced motion.
 */
export function SimmerPot() {
  return (
    <svg className="simmer-pot" viewBox="0 0 56 50" aria-hidden="true" focusable="false">
      <circle className="simmer-pot__bubble" cx="20" cy="20" r="2.5" />
      <circle className="simmer-pot__bubble simmer-pot__bubble--2" cx="30" cy="22" r="2" />
      <circle className="simmer-pot__bubble simmer-pot__bubble--3" cx="38" cy="20" r="2.5" />
      <g className="simmer-pot__lid">
        <path d="M10 20h36" />
        <circle cx="28" cy="16" r="3" />
      </g>
      <path className="simmer-pot__body" d="M8 24h40v14a8 8 0 0 1-8 8H16a8 8 0 0 1-8-8z" />
      <path className="simmer-pot__handles" d="M3 28h5M48 28h5" />
    </svg>
  );
}
