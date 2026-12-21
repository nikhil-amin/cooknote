/**
 * The CookNote logo: a recipe card taped to the counter, with a handwritten title and a chilli
 * (the index card of decision 0025). It sits before the "CookNote" wordmark, which names the
 * app in words, so the picture is decorative. The favicon and phone icons in `public/` draw the
 * same card; `public/favicon.svg` is a bolder version for 16 to 32 px.
 */
export function BrandMark() {
  return (
    <svg className="brand-mark" viewBox="0 0 64 64" aria-hidden="true" focusable="false">
      <g transform="rotate(-8 32 33)">
        <rect className="brand-mark__card" x="9" y="15" width="46" height="36" rx="3" />
        <path className="brand-mark__rule" d="M15 41h22" />
        <path className="brand-mark__title" d="M15 29c2.5-5.5 4.5 3 7-1s4.5 3 7-1 4 2 6 0" />
        <path
          className="brand-mark__chilli"
          d="M41 30c5 0 8.3 4.3 7.8 10-.4 4.2-3.1 6.8-6.3 7.3 2-3.1 2.7-6.3 2.1-9.4-.5-3.1-1.7-5.6-3.6-7.9z"
        />
        <path className="brand-mark__stem" d="M41 30c0-2.3 1.3-3.8 3.6-4" />
        <rect
          className="brand-mark__tape"
          x="23"
          y="10"
          width="18"
          height="9"
          rx="1"
          transform="rotate(4 32 14.5)"
        />
      </g>
    </svg>
  );
}
