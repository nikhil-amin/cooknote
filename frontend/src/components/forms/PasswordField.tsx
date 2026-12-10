import { useLayoutEffect, useRef, useState } from 'react';
import { describedByIds, FieldErrorText } from './TextField';
import './forms.css';

export interface PasswordFieldProps {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  hint?: string;
  error?: string;
  autoComplete: 'current-password' | 'new-password';
}

/**
 * Password input, hidden by default (FR-012), with a show/hide toggle that keeps the value and
 * the caret position.
 */
export function PasswordField({
  id,
  label,
  value,
  onChange,
  hint,
  error,
  autoComplete,
}: PasswordFieldProps) {
  const [visible, setVisible] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);
  const selection = useRef<[number | null, number | null] | null>(null);

  useLayoutEffect(() => {
    const input = inputRef.current;
    const saved = selection.current;
    if (input !== null && saved !== null) {
      input.setSelectionRange(saved[0], saved[1]);
      selection.current = null;
    }
  }, [visible]);

  const describedBy = describedByIds(id, hint, error);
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
      {error !== undefined && <FieldErrorText id={`${id}-error`} message={error} />}
      <div className="field__control">
        <input
          ref={inputRef}
          id={id}
          name={id}
          className="field__input"
          type={visible ? 'text' : 'password'}
          value={value}
          autoComplete={autoComplete}
          autoCapitalize="none"
          spellCheck={false}
          aria-invalid={error !== undefined ? true : undefined}
          aria-describedby={describedBy}
          onChange={(event) => {
            onChange(event.target.value);
          }}
        />
        <button
          type="button"
          className="field__toggle"
          aria-pressed={visible}
          aria-controls={id}
          onClick={() => {
            const input = inputRef.current;
            if (input !== null) {
              selection.current = [input.selectionStart, input.selectionEnd];
            }
            setVisible((current) => !current);
          }}
        >
          {visible ? 'Hide password' : 'Show password'}
        </button>
      </div>
    </div>
  );
}
