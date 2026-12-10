package com.nikhilamin.cooknote.submission.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import com.nikhilamin.cooknote.submission.analysis.Draft;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One submission as its owner sees it (contracts/submissions-api.md, SubmissionResponse). Members
 * that do not apply to the status are null. Never the failure category or detail (FR-014).
 */
public record SubmissionResponse(
        UUID id,
        SubmissionStatus status,
        String originalText,
        Instant submittedAt,
        Instant statusChangedAt,
        @Nullable Failure failure,
        @Nullable Retry retry,
        @Nullable Draft draft,
        @Nullable UUID recipeId) {

    public record Failure(FailureCategory.UserKind kind) {}

    public record Retry(boolean allowed, @Nullable Long availableInSeconds, int retriesUsed, int maxRetries) {}

    @Override
    public String toString() {
        return "SubmissionResponse[id=" + id + ", status=" + status + "]";
    }
}
