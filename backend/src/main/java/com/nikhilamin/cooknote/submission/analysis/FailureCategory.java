package com.nikhilamin.cooknote.submission.analysis;

/**
 * Why an analysis attempt failed (data-model.md analysis_attempt.failure_category). Users never
 * see the category, only its {@link #userKind()} (FR-014).
 */
public enum FailureCategory {
    EMPTY_RESPONSE,
    MALFORMED_OUTPUT,
    UNEXPECTED_FORMAT,
    SCHEMA_VIOLATION,
    RULE_VIOLATION,
    PROVIDER_ERROR,
    RATE_LIMITED,
    TIMEOUT,
    INTERRUPTED,
    UNEXPECTED_ERROR;

    /** The two user-facing failure kinds (contracts/submissions-api.md SubmissionResponse.failure). */
    public enum UserKind {
        ANALYSIS_FAILED,
        ANALYSER_UNAVAILABLE
    }

    public UserKind userKind() {
        return switch (this) {
            case TIMEOUT, RATE_LIMITED, PROVIDER_ERROR, INTERRUPTED -> UserKind.ANALYSER_UNAVAILABLE;
            default -> UserKind.ANALYSIS_FAILED;
        };
    }
}
