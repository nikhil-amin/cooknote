import { type ReactNode, type SyntheticEvent, useEffect, useRef, useState } from 'react';
import { FormErrorSummary } from '../../components/forms/FormErrorSummary';
import { codePointLength, TextAreaField } from '../../components/forms/TextAreaField';
import { describedByIds, FieldErrorText } from '../../components/forms/TextField';
import { isPhotoErrorCode } from '../../components/photo/photoMessages';
import { PhotoPicker } from '../../components/photo/PhotoPicker';
import { Icon } from '../../components/icons/Icon';
import { PhotoThumbnail } from '../../components/photo/PhotoThumbnail';
import type { RecipePhoto } from '../../components/photo/types';
import { summaryItems } from '../auth/formHelpers';
import {
  getSubmissionSettings,
  type RecipeEntry,
  type SubmissionFailure,
  type SubmissionSettings,
} from './submissionsApi';
import './submissions.css';

const TITLE_MAX = 200;
const INGREDIENTS_MAX = 5_000;
const METHOD_MAX = 10_000;

const hostedAiNotice = (provider: string) =>
  `Your title, ingredients and method are sent to ${provider}, an AI provider, to turn them into` +
  ' a recipe. Your photo and account details are not sent.';

const LOCAL_AI_NOTICE =
  'Your title, ingredients and method are analysed by an AI model on this server and are not sent' +
  ' to an outside service. Your photo and account details are not used.';

const NOT_SET_UP_NOTICE =
  'AI analysis is not set up yet. Your recipe will be saved, and analysed once it is.';

const NUMBER = new Intl.NumberFormat('en');

export const INGREDIENTS_HINT =
  'One ingredient per line, in your own words, for example ‘2 onions’ or ‘a little oil’.';
export const METHOD_HINT = 'How you cook it, in your own words.';

export const ENTRY_MESSAGES = {
  title: { required: 'Add a title.', tooLong: 'Use 200 characters or fewer for the title.' },
  ingredients: {
    required: 'Add the ingredients.',
    tooLong: 'Use 5,000 characters or fewer for the ingredients.',
  },
  method: {
    required: 'Add the method.',
    tooLong: 'Use 10,000 characters or fewer for the method.',
  },
} as const;

const FIELDS = ['title', 'ingredients', 'method'] as const;
const LIMITS = { title: TITLE_MAX, ingredients: INGREDIENTS_MAX, method: METHOD_MAX } as const;

/** The browser's own check, so a missing field is named without a request. */
function checkEntry(entry: RecipeEntry): Partial<Record<string, string>> {
  const errors: Partial<Record<string, string>> = {};
  for (const field of FIELDS) {
    if (entry[field].trim() === '') {
      errors[field] = ENTRY_MESSAGES[field].required;
    } else if (codePointLength(entry[field]) > LIMITS[field]) {
      errors[field] = ENTRY_MESSAGES[field].tooLong;
    }
  }
  return errors;
}

/**
 * The photo already stored with the entry. Whoever passes it also passes `photoSeed`, the entry id,
 * so the cover tint shown if that photo fails to load matches the entry's card in In review.
 */
export type CurrentPhotoProps =
  | { currentPhoto?: null; photoSeed?: undefined }
  | { currentPhoto: RecipePhoto | null; photoSeed: string };

export interface RecipeEntryFormBaseProps {
  entry: RecipeEntry;
  onChange: (entry: RecipeEntry) => void;
  /** A newly chosen photo, or null. */
  photo: File | null;
  onPhotoChange: (photo: File | null) => void;
  /** Whether the stored photo (see `currentPhoto`) is marked for removal, and the way to mark it. */
  removePhoto?: boolean;
  onRemovePhotoChange?: (remove: boolean) => void;
  readOnly?: boolean;
  /** Called only when the texts pass the browser's checks; returns the server's refusal. */
  onSubmit: () => Promise<SubmissionFailure | null>;
  submitLabel: string;
  busyLabel: string;
  /** Other actions next to the submit button. */
  children?: ReactNode;
}

export type RecipeEntryFormProps = RecipeEntryFormBaseProps & CurrentPhotoProps;

/**
 * The three texts and the optional photo of a recipe, shared by Add Recipe and Recipe in review. Whatever is typed or chosen stays
 * on screen after a refusal.
 */
export function RecipeEntryForm({
  entry,
  onChange,
  photo,
  onPhotoChange,
  currentPhoto = null,
  photoSeed = '',
  removePhoto = false,
  onRemovePhotoChange,
  readOnly = false,
  onSubmit,
  submitLabel,
  busyLabel,
  children,
}: RecipeEntryFormProps) {
  const [failure, setFailure] = useState<SubmissionFailure | null>(null);
  const [attempt, setAttempt] = useState(0);
  const [busy, setBusy] = useState(false);
  const [settings, setSettings] = useState<SubmissionSettings | null>(null);
  // Without the settings the form still works; the server checks every limit.
  useEffect(() => {
    let cancelled = false;
    void getSubmissionSettings().then((outcome) => {
      if (!cancelled && outcome.ok) {
        setSettings(outcome.value);
      }
    });
    return () => {
      cancelled = true;
    };
  }, []);
  // A second click before React re-renders the disabled button must not send again.
  const sending = useRef(false);

  function fail(next: SubmissionFailure) {
    setFailure(next);
    setAttempt((value) => value + 1);
  }

  async function send(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (sending.current || readOnly) {
      return;
    }
    const fieldErrors = checkEntry(entry);
    if (Object.keys(fieldErrors).length > 0) {
      fail({ fieldErrors, transient: false });
      return;
    }
    sending.current = true;
    setBusy(true);
    const refusal = await onSubmit();
    sending.current = false;
    setBusy(false);
    if (refusal === null) {
      setFailure(null);
    } else {
      fail(refusal);
    }
  }

  const errors = failure?.fieldErrors ?? {};
  const code = failure?.code;
  // A problem with the photo belongs next to the picker, not at the top of the form.
  const photoError =
    isPhotoErrorCode(code) || code === 'PHOTO_PROCESSING_BUSY' ? failure?.message : errors.photo;
  const message = photoError === failure?.message ? undefined : failure?.message;
  const summary = summaryItems(errors, [...FIELDS]);
  if (photoError !== undefined && !readOnly) {
    summary.push({ fieldId: 'photo', message: photoError });
  }
  // The server's total error names no field; it is shown against the last and longest one.
  if (errors.entry !== undefined) {
    summary.push({ fieldId: 'method', message: errors.entry });
  }
  const titleDescribedBy = describedByIds('title', undefined, errors.title);

  return (
    <form className="form" noValidate onSubmit={(event) => void send(event)}>
      <FormErrorSummary errors={summary} message={message} attempt={attempt} />
      {/* At the top: it says what will happen to everything below. */}
      {!readOnly && settings?.aiConfigured === false && (
        <p className="notice">{NOT_SET_UP_NOTICE}</p>
      )}
      <div className="field">
        <label className="field__label" htmlFor="title">
          Title
        </label>
        <input
          id="title"
          name="title"
          className="field__input"
          type="text"
          value={entry.title}
          maxLength={TITLE_MAX}
          required
          readOnly={readOnly}
          aria-invalid={errors.title !== undefined ? true : undefined}
          aria-describedby={titleDescribedBy}
          onChange={(event) => {
            onChange({ ...entry, title: event.target.value });
          }}
        />
        {errors.title !== undefined && <FieldErrorText id="title-error" message={errors.title} />}
      </div>
      <TextAreaField
        id="ingredients"
        label="Ingredients"
        hint={INGREDIENTS_HINT}
        value={entry.ingredients}
        onChange={(ingredients) => {
          onChange({ ...entry, ingredients });
        }}
        error={errors.ingredients}
        rows={5}
        maxLength={INGREDIENTS_MAX}
        required
        readOnly={readOnly}
      />
      <TextAreaField
        id="method"
        label="Method"
        hint={METHOD_HINT}
        value={entry.method}
        onChange={(method) => {
          onChange({ ...entry, method });
        }}
        error={errors.method}
        rows={8}
        maxLength={METHOD_MAX}
        required
        readOnly={readOnly}
      />
      {settings !== null && !readOnly && (
        <TotalCount entry={entry} max={settings.maxEntryCharacters} />
      )}

      {currentPhoto !== null && photo === null && !removePhoto && (
        <div className="entry-photo">
          <p className="field__label">Current photo</p>
          <PhotoThumbnail photo={currentPhoto} seed={photoSeed} />
          {!readOnly && onRemovePhotoChange !== undefined && (
            <div className="form__actions">
              <button
                type="button"
                className="button button--secondary"
                onClick={() => {
                  onRemovePhotoChange(true);
                }}
              >
                Remove current photo
              </button>
            </div>
          )}
        </div>
      )}
      {currentPhoto !== null && removePhoto && !readOnly && (
        <div className="entry-photo">
          <p role="status">The current photo will be removed when you save.</p>
          <div className="form__actions">
            <button
              type="button"
              className="button button--secondary"
              onClick={() => {
                onRemovePhotoChange?.(false);
              }}
            >
              Keep current photo
            </button>
          </div>
        </div>
      )}
      {!readOnly && (
        <PhotoPicker
          id="photo"
          file={photo}
          onChange={(file) => {
            onPhotoChange(file);
            if (file !== null) {
              onRemovePhotoChange?.(false);
            }
          }}
          error={photoError}
          disabled={busy}
        />
      )}

      {!readOnly && settings?.aiProvider && (
        <p className="notice">{hostedAiNotice(settings.aiProvider)}</p>
      )}
      {!readOnly && settings?.aiLocal && <p className="notice">{LOCAL_AI_NOTICE}</p>}

      <div className="form__actions form__actions--end">
        {!readOnly && (
          <button type="submit" className="button button--primary" disabled={busy}>
            {busy && <Icon name="spinner" className="button__spinner" />}
            {busy ? busyLabel : submitLabel}
          </button>
        )}
        {children}
      </div>
    </form>
  );
}

/**
 * The characters of the three texts together. Screen readers hear it only when it
 * comes near the limit and when it passes it, not on every key.
 */
function TotalCount({ entry, max }: { entry: RecipeEntry; max: number }) {
  const length = FIELDS.reduce((total, field) => total + codePointLength(entry[field]), 0);
  const limit = NUMBER.format(max);
  let announcement = '';
  if (length > max) {
    announcement = `You are over the ${limit} character limit.`;
  } else if (length >= max * 0.9) {
    announcement = `You are close to the ${limit} character limit.`;
  }
  return (
    <>
      <p className={length > max ? 'field__count field__count--over' : 'field__count'}>
        {`${NUMBER.format(length)} of ${limit} characters`}
      </p>
      <p className="visually-hidden" aria-live="polite" data-testid="total-announcement">
        {announcement}
      </p>
    </>
  );
}
