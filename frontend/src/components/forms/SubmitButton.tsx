import type { ReactNode } from 'react';
import { Icon } from '../icons/Icon';
import './forms.css';

export interface SubmitButtonProps {
  busy: boolean;
  busyLabel: string;
  children: ReactNode;
  variant?: 'primary' | 'danger';
}

/** Form submit button, disabled with a busy label while the request is in progress (FR-033). */
export function SubmitButton({
  busy,
  busyLabel,
  children,
  variant = 'primary',
}: SubmitButtonProps) {
  return (
    <button
      type="submit"
      className={variant === 'danger' ? 'button button--danger' : 'button button--primary'}
      disabled={busy}
    >
      {busy ? (
        <>
          <Icon name="spinner" className="button__spinner" />
          {busyLabel}
        </>
      ) : (
        children
      )}
    </button>
  );
}
