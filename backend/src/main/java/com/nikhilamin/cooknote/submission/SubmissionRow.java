package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One {@code submission} row as read by its owner (data-model.md submission.*). {@code title} and
 * {@code ingredients} are null only for entries created before feature 010.
 */
public record SubmissionRow(
        UUID id,
        UUID ownerId,
        @Nullable String title,
        @Nullable String ingredients,
        String method,
        SubmissionStatus status,
        int version,
        UUID plannedRecipeId,
        Instant createdAt,
        Instant statusChangedAt,
        int attemptCount,
        int retryCount,
        int recoveryCount,
        @Nullable Instant leaseExpiresAt,
        @Nullable Instant lastFailedAt,
        @Nullable FailureCategory lastFailureCategory,
        @Nullable UUID recipeId) {

    @Override
    public String toString() {
        // Never the texts (FR-021).
        return "SubmissionRow[id=" + id + ", status=" + status + ", attemptCount=" + attemptCount + "]";
    }
}
