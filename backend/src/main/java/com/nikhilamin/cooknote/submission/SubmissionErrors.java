package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Submission errors and their API codes (contracts/submissions-api.md, "Error codes added by this
 * feature"). Rendered as RFC 9457 problem details by the shared {@code ApiExceptionHandler}.
 * {@code VALIDATION_FAILED} uses the shared {@code ValidationFailedException}.
 */
public final class SubmissionErrors {

    private SubmissionErrors() {}

    /** 404: unknown, malformed or another user's ID; all look the same (FR-026, SC-008). */
    public static final class SubmissionNotFoundException extends ApiProblemException {
        public SubmissionNotFoundException() {
            super(HttpStatus.NOT_FOUND, "SUBMISSION_NOT_FOUND", "This submission could not be found.");
        }
    }

    /** 409: the action does not fit the current status. */
    public static final class SubmissionStatusConflictException extends ApiProblemException {
        private final SubmissionStatus current;

        public SubmissionStatusConflictException(SubmissionStatus current) {
            super(
                    HttpStatus.CONFLICT,
                    "SUBMISSION_STATUS_CONFLICT",
                    "This submission has changed. Refresh to see its current state.");
            this.current = current;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("currentStatus", current.name());
        }
    }

    /** 429: the retry cooldown is still running (FR-016), with Retry-After. */
    public static final class RetryNotYetAvailableException extends ApiProblemException {
        private final long retryAfterSeconds;

        public RetryNotYetAvailableException(long retryAfterSeconds) {
            super(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "RETRY_NOT_YET_AVAILABLE",
                    "You can retry in " + retryAfterSeconds + (retryAfterSeconds == 1 ? " second." : " seconds."));
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("retryAfterSeconds", retryAfterSeconds);
        }

        @Override
        public HttpHeaders headers() {
            HttpHeaders headers = new HttpHeaders();
            headers.set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            return headers;
        }
    }

    /** 409: every owner retry has been used (FR-017). */
    public static final class RetryLimitReachedException extends ApiProblemException {
        public RetryLimitReachedException() {
            super(
                    HttpStatus.CONFLICT,
                    "RETRY_LIMIT_REACHED",
                    "This recipe has reached its retry limit. You can delete it and add it again.");
        }
    }

    /** 409: the analysis is running, so the entry cannot be changed or deleted. */
    public static final class SubmissionLockedException extends ApiProblemException {
        private final SubmissionStatus current;

        public SubmissionLockedException(SubmissionStatus current) {
            super(
                    HttpStatus.CONFLICT,
                    "SUBMISSION_LOCKED",
                    "The AI is reviewing this recipe right now. You can edit it once it is saved.");
            this.current = current;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("currentStatus", current.name());
        }
    }

    /** 409: the edit was made on an older version of the entry. */
    public static final class SubmissionVersionConflictException extends ApiProblemException {
        public SubmissionVersionConflictException() {
            super(
                    HttpStatus.CONFLICT,
                    "SUBMISSION_VERSION_CONFLICT",
                    "This recipe was changed somewhere else. Reload to see the latest version.");
        }
    }

    /** 409: the entry is already a recipe; names it. */
    public static final class SubmissionAlreadySavedException extends ApiProblemException {
        private final UUID recipeId;

        public SubmissionAlreadySavedException(UUID recipeId) {
            super(HttpStatus.CONFLICT, "SUBMISSION_ALREADY_SAVED", "This recipe has already been saved.");
            this.recipeId = recipeId;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("recipeId", recipeId.toString());
        }
    }
}
