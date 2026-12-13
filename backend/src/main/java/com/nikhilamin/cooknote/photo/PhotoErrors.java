package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import org.springframework.http.HttpStatus;

/**
 * Photo errors and their API codes (contracts/photos-api.md, "Error codes added by this feature").
 * Rendered as RFC 9457 problem details by the shared {@code ApiExceptionHandler}.
 */
public final class PhotoErrors {

    private PhotoErrors() {}

    /** 413: more than 5 MiB (FR-006, research R13). */
    public static final class PhotoTooLargeException extends ApiProblemException {
        public PhotoTooLargeException() {
            super(
                    HttpStatus.CONTENT_TOO_LARGE,
                    "PHOTO_TOO_LARGE",
                    "This photo is larger than 5 MB. Choose a smaller photo.");
        }
    }

    /** 415: declared type or content not JPEG, PNG or WebP, the two do not match, or animated. */
    public static final class PhotoUnsupportedTypeException extends ApiProblemException {
        public PhotoUnsupportedTypeException() {
            super(
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "PHOTO_UNSUPPORTED_TYPE",
                    "This file is not a supported photo. Use a JPEG, PNG or WebP image.");
        }
    }

    /** 400: corrupted, truncated or undecodable (FR-007, research R3). */
    public static final class PhotoInvalidImageException extends ApiProblemException {
        public PhotoInvalidImageException() {
            super(
                    HttpStatus.BAD_REQUEST,
                    "PHOTO_INVALID_IMAGE",
                    "This photo could not be read. It may be damaged. Choose another photo.");
        }
    }

    /** 400: more than 12,000 px a side or 40 megapixels (FR-008, research R3). */
    public static final class PhotoDimensionsTooLargeException extends ApiProblemException {
        public PhotoDimensionsTooLargeException() {
            super(
                    HttpStatus.BAD_REQUEST,
                    "PHOTO_DIMENSIONS_TOO_LARGE",
                    "This photo's dimensions are too large. Choose a photo of at most 40 megapixels.");
        }
    }

    /**
     * 503: every photo job slot stayed busy for the whole wait (research R14). Nothing was stored;
     * the same upload may simply be sent again.
     */
    public static final class PhotoProcessingBusyException extends ApiProblemException {
        public PhotoProcessingBusyException() {
            super(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "PHOTO_PROCESSING_BUSY",
                    "Too many photos are being processed right now. Try again in a moment.");
        }
    }

    /**
     * 404: unknown or malformed photo ID, unknown variant, a replaced or removed photo, or a private
     * recipe's photo asked for by anyone but its owner; all look the same (FR-013, SC-005).
     */
    public static final class PhotoNotFoundException extends ApiProblemException {
        public PhotoNotFoundException() {
            super(HttpStatus.NOT_FOUND, "PHOTO_NOT_FOUND", "This photo could not be found.");
        }
    }
}
