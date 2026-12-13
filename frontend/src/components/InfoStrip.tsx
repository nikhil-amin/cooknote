import type { ReactNode } from 'react';

export interface InfoItem {
  label: string;
  /** null when the recipe does not say. */
  value: ReactNode;
}

/**
 * The packet's ruled information strip: a row of label/value cells (research R7). On cards every
 * cell stays, so all cards keep one shape, and a missing value reads "Not given". With `omitEmpty`
 * (recipe details) items without a value are left out, so no label stands empty.
 */
export function InfoStrip({
  items,
  omitEmpty = false,
  className,
}: {
  items: InfoItem[];
  omitEmpty?: boolean;
  className?: string;
}) {
  const shown = omitEmpty ? items.filter((item) => item.value !== null) : items;
  return (
    <dl className={className === undefined ? 'info-strip' : `info-strip ${className}`}>
      {shown.map((item) => (
        <div key={item.label} className="info-strip__cell">
          <dt className="info-strip__label">{item.label}</dt>{' '}
          <dd className="info-strip__value">{item.value ?? 'Not given'}</dd>
        </div>
      ))}
    </dl>
  );
}
