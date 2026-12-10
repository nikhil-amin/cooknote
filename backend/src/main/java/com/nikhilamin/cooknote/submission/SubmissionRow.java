package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One {@code submission} row as read by its owner (data-model.md submission.*). */
public record SubmissionRow(
        UUID id,
        UUID ownerId,
        String originalText,
        SubmissionStatus status,
        Instant createdAt,
        Instant statusChangedAt,
        int attemptCount,
        int retryCount,
        int recoveryCount,
        @Nullable Instant leaseExpiresAt,
        @Nullable Instant lastFailedAt,
        @Nullable FailureCategory lastFailureCategory,
        @Nullable String draftJson,
        @Nullable UUID recipeId) {

    @Override
    public String toString() {
        // Never the text or the draft (FR-028).
        return "SubmissionRow[id=" + id + ", status=" + status + ", attemptCount=" + attemptCount + "]";
    }
}
