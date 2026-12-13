/** What a photo may be, and what the user is told when it is not (008 contracts/photos-api.md). */

/** The types the file chooser offers and the browser accepts. */
export const ACCEPTED_TYPES = ['image/jpeg', 'image/png', 'image/webp'] as const;

export const ACCEPT_ATTRIBUTE = ACCEPTED_TYPES.join(',');

/** 5 MiB, the server's limit (FR-006). */
export const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

export const PHOTO_LABEL = 'Finished-dish photo (optional)';

export const PHOTO_HINT = 'JPEG, PNG or WebP, up to 5 MB.';

export const PHOTO_MESSAGES = {
  PHOTO_TOO_LARGE: 'This photo is larger than 5 MB. Choose a smaller photo.',
  PHOTO_UNSUPPORTED_TYPE: 'This file is not a supported photo. Use a JPEG, PNG or WebP image.',
  PHOTO_INVALID_IMAGE: 'This photo could not be read. It may be damaged. Choose another photo.',
  PHOTO_DIMENSIONS_TOO_LARGE:
    "This photo's dimensions are too large. Choose a photo of at most 40 megapixels.",
  PHOTO_NOT_FOUND: 'This photo could not be found.',
} as const;

export type PhotoErrorCode = keyof typeof PHOTO_MESSAGES;

/** Network or server failure while uploading (contracts/ui-screens.md). */
export const PHOTO_UPLOAD_FAILED =
  'Your photo could not be uploaded. Check your connection and try again.';

/**
 * The server had no free slot to process the photo in time (503). Not a problem with the photo, so
 * not in {@link PHOTO_MESSAGES}: the same file may simply be sent again.
 */
export const PHOTO_PROCESSING_BUSY = 'PHOTO_PROCESSING_BUSY';

export function isPhotoErrorCode(code: string | undefined): code is PhotoErrorCode {
  return code !== undefined && code in PHOTO_MESSAGES;
}

/** The message for a photo error code from the server. */
export function photoMessage(code: PhotoErrorCode): string {
  return PHOTO_MESSAGES[code];
}

/**
 * The browser's own check of a chosen file (spec US1 scenario 4): the message to show, or null when
 * the file may be sent. The server checks again, including the content.
 */
export function checkPhotoFile(file: File): string | null {
  if (!(ACCEPTED_TYPES as readonly string[]).includes(file.type)) {
    return PHOTO_MESSAGES.PHOTO_UNSUPPORTED_TYPE;
  }
  if (file.size > MAX_PHOTO_BYTES) {
    return PHOTO_MESSAGES.PHOTO_TOO_LARGE;
  }
  return null;
}

/** A file size as people read it: "820 KB", "4.7 MB". */
export function formatFileSize(bytes: number): string {
  if (bytes < 1024 * 1024) {
    return `${String(Math.max(1, Math.round(bytes / 1024)))} KB`;
  }
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}
