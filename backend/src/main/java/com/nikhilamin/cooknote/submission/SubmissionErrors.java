package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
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

    /** 503: no analyzer is configured (014 FR-005). No Retry-After: nobody knows when one will be. */
    public static final class AnalysisNotConfiguredException extends ApiProblemException {
        public AnalysisNotConfiguredException() {
            super(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ANALYSIS_NOT_CONFIGURED",
                    "AI analysis is not set up yet. Your recipe will be analysed once it is.");
        }
    }

    /** 503: the month's AI budget is used up (012 FR-013a), with Retry-After. */
    public static final class AnalysisPausedException extends ApiProblemException {
        private static final DateTimeFormatter DAY =
                DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).withZone(ZoneOffset.UTC);

        private final Instant resumesAt;
        private final long retryAfterSeconds;

        public AnalysisPausedException(Instant resumesAt, long retryAfterSeconds) {
            super(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "ANALYSIS_PAUSED",
                    "AI analysis is paused until " + DAY.format(resumesAt)
                            + ". It may resume sooner if the budget is raised.");
            this.resumesAt = resumesAt;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("resumesAt", resumesAt.toString());
        }

        @Override
        public HttpHeaders headers() {
            return retryAfter(retryAfterSeconds);
        }
    }

    /** 429: the owner has used today's analyses (012 FR-012), with Retry-After. */
    public static final class DailyAnalysisLimitReachedException extends ApiProblemException {
        private static final DateTimeFormatter TIME =
                DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC);

        private final Instant availableAt;
        private final long retryAfterSeconds;

        public DailyAnalysisLimitReachedException(int limit, Instant availableAt, long retryAfterSeconds) {
            super(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "DAILY_ANALYSIS_LIMIT_REACHED",
                    "You have reached today's limit of " + limit + " analyses. You can retry after "
                            + TIME.format(availableAt) + " UTC.");
            this.availableAt = availableAt;
            this.retryAfterSeconds = retryAfterSeconds;
        }

        @Override
        public Map<String, Object> properties() {
            return Map.of("availableAt", availableAt.toString(), "retryAfterSeconds", retryAfterSeconds);
        }

        @Override
        public HttpHeaders headers() {
            return retryAfter(retryAfterSeconds);
        }
    }

    private static HttpHeaders retryAfter(long seconds) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
        return headers;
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
