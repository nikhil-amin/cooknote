import { useCallback, useRef, useState } from 'react';
import { FieldErrorText } from '../forms/TextField';
import { Icon } from '../icons/Icon';
import '../forms/forms.css';
import {
  ACCEPT_ATTRIBUTE,
  PHOTO_HINT,
  PHOTO_LABEL,
  checkPhotoFile,
  formatFileSize,
} from './photoMessages';
import './photo.css';

export interface PhotoPickerProps {
  /** Id of the main button, so the form's error summary can link to it. */
  id: string;
  /** The attached file, or null. */
  file: File | null;
  /** Called with a file that passed the browser's checks, or null when it is removed. */
  onChange: (file: File | null) => void;
  /** A photo error from the server, shown next to the picker. */
  error?: string;
  disabled?: boolean;
}

/**
 * Chooses the finished-dish photo of a draft (008 contracts/ui-screens.md `PhotoPicker`): type and
 * size are checked in the browser, an attached file shows a preview and its size, and errors are
 * announced next to the picker.
 */
export function PhotoPicker({ id, file, onChange, error, disabled = false }: PhotoPickerProps) {
  const input = useRef<HTMLInputElement>(null);
  const [browserError, setBrowserError] = useState<string | null>(null);
  const message = browserError ?? error;
  const labelId = `${id}-label`;
  const hintId = `${id}-hint`;
  const errorId = `${id}-error`;
  const describedBy = message === undefined ? hintId : `${hintId} ${errorId}`;

  function choose() {
    input.current?.click();
  }

  return (
    <div className="photo-picker" role="group" aria-labelledby={labelId}>
      <p id={labelId} className="field__label">
        {PHOTO_LABEL}
      </p>
      <p id={hintId} className="field__hint">
        {PHOTO_HINT}
      </p>
      <div role="alert">
        {message !== undefined && <FieldErrorText id={errorId} message={message} />}
      </div>
      <input
        ref={input}
        id={`${id}-input`}
        className="visually-hidden"
        type="file"
        accept={ACCEPT_ATTRIBUTE}
        tabIndex={-1}
        // Opened only through the visible button, so assistive technology sees one control.
        aria-hidden="true"
        aria-labelledby={labelId}
        aria-describedby={describedBy}
        disabled={disabled}
        onChange={(event) => {
          const chosen = event.target.files?.[0];
          // Cleared, so choosing the same file again is noticed.
          event.target.value = '';
          if (chosen === undefined) {
            return;
          }
          const problem = checkPhotoFile(chosen);
          setBrowserError(problem);
          if (problem === null) {
            onChange(chosen);
          }
        }}
      />
      {file !== null ? (
        <div className="photo-picker__attached">
          <div className="photo-frame photo-picker__frame">
            <PreviewImage file={file} />
          </div>
          <p className="photo-picker__size">{formatFileSize(file.size)}</p>
          <div className="form__actions">
            <button
              id={id}
              type="button"
              className="button button--secondary"
              aria-describedby={describedBy}
              disabled={disabled}
              onClick={choose}
            >
              Choose a different photo
            </button>
            <button
              type="button"
              className="button button--secondary"
              disabled={disabled}
              onClick={() => {
                setBrowserError(null);
                onChange(null);
              }}
            >
              Remove photo
            </button>
          </div>
        </div>
      ) : (
        <div className="form__actions">
          <button
            id={id}
            type="button"
            className="button button--secondary"
            aria-describedby={describedBy}
            disabled={disabled}
            onClick={choose}
          >
            <Icon name="camera" />
            Choose photo
          </button>
        </div>
      )}
    </div>
  );
}

/**
 * The chosen file as an image. Its object URL is made when the image is attached and revoked when
 * the file changes or the image goes (a ref callback with cleanup, so no state is involved).
 */
function PreviewImage({ file }: { file: File }) {
  const attach = useCallback(
    (image: HTMLImageElement | null) => {
      if (image === null) {
        return undefined;
      }
      const url = URL.createObjectURL(file);
      image.src = url;
      return () => {
        URL.revokeObjectURL(url);
      };
    },
    [file],
  );
  return <img ref={attach} className="photo-picker__preview" alt="Preview of your photo" />;
}
