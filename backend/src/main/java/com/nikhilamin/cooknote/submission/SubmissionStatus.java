package com.nikhilamin.cooknote.submission;

import java.util.EnumSet;
import java.util.Set;

/** The five submission statuses and the only allowed transitions (FR-005, data-model.md). */
public enum SubmissionStatus {
    PENDING_ANALYSIS,
    PROCESSING,
    FAILED,
    ANALYSIS_READY,
    SAVED;

    /** True if a statement may move a submission from this status to {@code target}. */
    public boolean canTransitionTo(SubmissionStatus target) {
        return allowedTargets().contains(target);
    }

    private Set<SubmissionStatus> allowedTargets() {
        return switch (this) {
            case PENDING_ANALYSIS -> EnumSet.of(PROCESSING);
            case PROCESSING -> EnumSet.of(ANALYSIS_READY, FAILED, PENDING_ANALYSIS);
            case FAILED -> EnumSet.of(PENDING_ANALYSIS);
            case ANALYSIS_READY -> EnumSet.of(SAVED);
            case SAVED -> EnumSet.noneOf(SubmissionStatus.class);
        };
    }

    /** Statuses shown in the user's list (FR-020). */
    public boolean isOpen() {
        return this != SAVED;
    }
}
