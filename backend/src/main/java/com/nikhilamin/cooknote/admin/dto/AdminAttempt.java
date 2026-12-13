package com.nikhilamin.cooknote.admin.dto;

import com.nikhilamin.cooknote.submission.AttemptOutcome;
import com.nikhilamin.cooknote.submission.AttemptTrigger;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * One analysis attempt as an administrator sees it, technical failure detail included (FR-013).
 *
 * @param triggeredByUsername the administrator, for {@code ADMIN_RETRY} only
 */
public record AdminAttempt(
        int number,
        AttemptTrigger trigger,
        @Nullable String triggeredByUsername,
        Instant startedAt,
        @Nullable Instant finishedAt,
        AttemptOutcome outcome,
        @Nullable FailureCategory failureCategory,
        @Nullable String failureDetail) {

    @Override
    public String toString() {
        // The failure detail stays out of logs.
        return "AdminAttempt[number=" + number + ", outcome=" + outcome + "]";
    }
}
