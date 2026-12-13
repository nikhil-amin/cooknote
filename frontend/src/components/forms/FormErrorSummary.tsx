import { useEffect, useRef } from 'react';
import { Icon } from '../icons/Icon';
import './forms.css';

export interface SummaryItem {
  fieldId: string;
  message: string;
}

export interface FormErrorSummaryProps {
  /** Field problems, each linked to its field. */
  errors: SummaryItem[];
  /** A problem with the whole form (e.g. wrong credentials, server unreachable). */
  message?: string;
  /** Changes on every failed submit, so focus moves here again even if the errors are the same. */
  attempt: number;
}

/**
 * Lists the problems of a failed submit and takes focus, so screen readers read it once
 * (`role="alert"` is deliberately not used, to avoid a double announcement).
 */
export function FormErrorSummary({ errors, message, attempt }: FormErrorSummaryProps) {
  const ref = useRef<HTMLDivElement>(null);
  const visible = errors.length > 0 || message !== undefined;

  useEffect(() => {
    if (visible) {
      ref.current?.focus();
    }
  }, [attempt, visible]);

  if (!visible) {
    return null;
  }

  return (
    <div ref={ref} className="form-summary" tabIndex={-1} aria-labelledby="form-summary-title">
      <h2 id="form-summary-title" className="form-summary__title">
        <Icon name="alert" />
        {errors.length > 0 ? 'Please check the following' : 'Something needs attention'}
      </h2>
      {message !== undefined && <p className="form-summary__message">{message}</p>}
      {errors.length > 0 && (
        <ul className="form-summary__list">
          {errors.map((error) => (
            <li key={`${error.fieldId}-${error.message}`}>
              <a
                href={`#${error.fieldId}`}
                onClick={(event) => {
                  event.preventDefault();
                  document.getElementById(error.fieldId)?.focus();
                }}
              >
                {error.message}
              </a>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
