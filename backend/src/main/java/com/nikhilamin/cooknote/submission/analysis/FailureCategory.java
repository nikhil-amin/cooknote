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
    UNEXPECTED_ERROR,
    /** The provider declined to answer (012 research R4). */
    REFUSED,
    /** Not sent: the month's AI budget is used up (012 research R8). */
    BUDGET_REACHED,
    /** Not sent: the owner has used the day's analyses (012 research R8). */
    DAILY_LIMIT_REACHED;

    /** The user-facing failure kinds (contracts/submissions-api.md SubmissionResponse.failure). */
    public enum UserKind {
        ANALYSIS_FAILED,
        ANALYSER_UNAVAILABLE,
        DAILY_LIMIT_REACHED
    }

    public UserKind userKind() {
        return switch (this) {
            case TIMEOUT, RATE_LIMITED, PROVIDER_ERROR, INTERRUPTED, BUDGET_REACHED -> UserKind.ANALYSER_UNAVAILABLE;
            case DAILY_LIMIT_REACHED -> UserKind.DAILY_LIMIT_REACHED;
            default -> UserKind.ANALYSIS_FAILED;
        };
    }
}
