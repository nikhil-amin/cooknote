package com.nikhilamin.cooknote.admin.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An unfinished submission as an administrator sees it (contracts/admin-api.md). There is
 * deliberately no draft, recipe or photo member (FR-014).
 */
public record AdminSubmissionDetail(
        UUID id,
        SubmissionStatus status,
        String ownerUsername,
        Instant submittedAt,
        Instant statusChangedAt,
        String originalText,
        List<AdminAttempt> attempts) {

    @Override
    public String toString() {
        // The original text stays out of logs.
        return "AdminSubmissionDetail[id=" + id + ", status=" + status + "]";
    }
}
