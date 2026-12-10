import type { Ref } from 'react';
import './forms.css';

export interface TextFieldProps {
  id: string;
  label: string;
  value: string;
  onChange: (value: string) => void;
  hint?: string;
  error?: string;
  autoComplete?: string;
  inputRef?: Ref<HTMLInputElement>;
}

/** Text input with a visible label, an optional hint and an error linked for assistive technology. */
export function TextField({
  id,
  label,
  value,
  onChange,
  hint,
  error,
  autoComplete,
  inputRef,
}: TextFieldProps) {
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
      <input
        ref={inputRef}
        id={id}
        name={id}
        className="field__input"
        type="text"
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
    </div>
  );
}

export function FieldErrorText({ id, message }: { id: string; message: string }) {
  return (
    <p id={id} className="field__error">
      <span className="field__error-icon" aria-hidden="true">
        !
      </span>
      {message}
    </p>
  );
}

export function describedByIds(id: string, hint?: string, error?: string): string | undefined {
  const ids = [
    hint !== undefined ? `${id}-hint` : null,
    error !== undefined ? `${id}-error` : null,
  ];
  const joined = ids.filter((value) => value !== null).join(' ');
  return joined === '' ? undefined : joined;
}
