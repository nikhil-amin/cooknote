import type { CSSProperties, Ref } from 'react';
import { describedByIds, FieldErrorText } from './TextField';
import './forms.css';

export interface TextAreaFieldProps {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  hint?: string;
  error?: string;
  rows?: number;
  /** Shows a "N / max" count of Unicode code points (the unit the backend counts). */
  maxLength?: number;
  textAreaRef?: Ref<HTMLTextAreaElement>;
  required?: boolean;
  readOnly?: boolean;
}

/** Code points, not UTF-16 units: an emoji counts as one character, as on the server. */
export function codePointLength(value: string): number {
  return Array.from(value).length;
}

const NUMBER = new Intl.NumberFormat('en');

/**
 * Multi-line input with a visible label, an optional hint, an error linked for assistive
 * technology and an optional character count, announced politely only within 10% of the limit
 * (contracts/ui-screens.md "New shared components").
 */
export function TextAreaField({
  id,
  label,
  value,
  onChange,
  hint,
  error,
  rows = 4,
  maxLength,
  textAreaRef,
  required,
  readOnly,
}: TextAreaFieldProps) {
  const describedBy = describedByIds(id, hint, error);
  const length = codePointLength(value);
  const nearLimit = maxLength !== undefined && length >= maxLength * 0.9;
  return (
    <div className="field">
      <label className="field__label" htmlFor={id}>
        {label}
      </label>
      {hint !== undefined && (
        <p id={`${id}-hint`} className="field__hint">
          {hint}
        </p>
      )}
      <textarea
        ref={textAreaRef}
        id={id}
        name={id}
        className="field__input field__textarea"
        rows={rows}
        style={{ '--rows': rows } as CSSProperties}
        value={value}
        required={required}
        readOnly={readOnly}
        aria-invalid={error !== undefined ? true : undefined}
        aria-describedby={describedBy}
        onChange={(event) => {
          onChange(event.target.value);
        }}
      />
      {error !== undefined && <FieldErrorText id={`${id}-error`} message={error} />}
      {maxLength !== undefined && (
        <p
          id={`${id}-count`}
          className={length > maxLength ? 'field__count field__count--over' : 'field__count'}
          aria-live={nearLimit ? 'polite' : 'off'}
        >
          {NUMBER.format(length)} / {NUMBER.format(maxLength)}
        </p>
      )}
    </div>
  );
}
