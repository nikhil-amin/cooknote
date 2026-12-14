package com.nikhilamin.cooknote.submission.dto;

import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import com.nikhilamin.cooknote.submission.RetryPolicy;
import com.nikhilamin.cooknote.submission.SubmissionStatus;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One entry as its owner sees it (010 contracts/submissions-api.md, SubmissionResponse). Members
 * that do not apply to the status are null. Never the failure category or detail.
 */
public record SubmissionResponse(
        UUID id,
        SubmissionStatus status,
        @Nullable String title,
        @Nullable String ingredients,
        String method,
        int version,
        @Nullable RecipePhoto photo,
        Instant submittedAt,
        Instant statusChangedAt,
        boolean editable,
        @Nullable LockReason lockReason,
        @Nullable Failure failure,
        @Nullable Retry retry,
        @Nullable UUID recipeId) {

    /** Why an edit would be refused now. */
    public enum LockReason {
        ANALYSING,
        RETRY_LIMIT_REACHED,
        SAVED
    }

    public record Failure(FailureCategory.UserKind kind) {}

    /** @param blockedBy why Retry would be refused now; null when allowed */
    public record Retry(
            boolean allowed,
            @Nullable Long availableInSeconds,
            RetryPolicy.@Nullable BlockedBy blockedBy,
            int retriesUsed,
            int maxRetries) {}

    @Override
    public String toString() {
        return "SubmissionResponse[id=" + id + ", status=" + status + "]";
    }
}
