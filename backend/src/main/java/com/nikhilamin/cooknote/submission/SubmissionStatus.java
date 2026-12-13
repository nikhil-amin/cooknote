package com.nikhilamin.cooknote.submission;

import java.util.EnumSet;
import java.util.Set;

/** The four submission statuses and the only allowed transitions (010 data-model.md). */
public enum SubmissionStatus {
    PENDING_ANALYSIS,
    PROCESSING,
    FAILED,
    SAVED;

    /** True if a statement may move a submission from this status to {@code target}. */
    public boolean canTransitionTo(SubmissionStatus target) {
        return allowedTargets().contains(target);
    }

    private Set<SubmissionStatus> allowedTargets() {
        return switch (this) {
            case PENDING_ANALYSIS -> EnumSet.of(PROCESSING);
            case PROCESSING -> EnumSet.of(SAVED, FAILED, PENDING_ANALYSIS);
            case FAILED -> EnumSet.of(PENDING_ANALYSIS);
            case SAVED -> EnumSet.noneOf(SubmissionStatus.class);
        };
    }

    /** Statuses shown in the In review group: everything that is not yet a recipe. */
    public boolean isOpen() {
        return this != SAVED;
    }
}
