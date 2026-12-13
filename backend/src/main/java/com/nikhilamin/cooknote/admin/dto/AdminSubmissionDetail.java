package com.nikhilamin.cooknote.admin.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * An unfinished submission as an administrator sees it (contracts/admin-api.md). There is
 * deliberately no recipe or photo member (FR-014). Title and ingredients are null only for
 * entries created before feature 010.
 */
public record AdminSubmissionDetail(
        UUID id,
        SubmissionStatus status,
        String ownerUsername,
        Instant submittedAt,
        Instant statusChangedAt,
        @Nullable String title,
        @Nullable String ingredients,
        String method,
        List<AdminAttempt> attempts) {

    @Override
    public String toString() {
        // The texts stay out of logs.
        return "AdminSubmissionDetail[id=" + id + ", status=" + status + "]";
    }
}
