package com.nikhilamin.cooknote.admin.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.UUID;

/** One row of an administrator's list (contracts/admin-api.md). */
public record AdminSubmissionSummary(
        UUID id,
        SubmissionStatus status,
        String ownerUsername,
        Instant submittedAt,
        Instant statusChangedAt,
        int attemptCount,
        String textPreview) {

    @Override
    public String toString() {
        // The preview is original text and stays out of logs.
        return "AdminSubmissionSummary[id=" + id + ", status=" + status + "]";
    }
}
