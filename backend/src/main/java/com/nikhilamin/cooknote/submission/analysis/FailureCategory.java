package com.nikhilamin.cooknote.submission.analysis;

/**
 * Why an analysis attempt failed. Users never
 * see the category, only its {@link #userKind()}.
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
    /** The provider declined to answer. */
    REFUSED,
    /** Not sent: the month's AI budget is used up. */
    BUDGET_REACHED,
    /** Not sent: the owner has used the day's analyses. */
    DAILY_LIMIT_REACHED;

    /** The user-facing failure kinds. */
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
