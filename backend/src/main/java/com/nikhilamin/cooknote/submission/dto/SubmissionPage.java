package com.nikhilamin.cooknote.submission.dto;

import com.nikhilamin.cooknote.submission.SubmissionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A page of the owner's open submissions, newest first (contracts/submissions-api.md, FR-020). */
public record SubmissionPage(List<Item> items, int page, int size, boolean hasMore) {

    public record Item(UUID id, SubmissionStatus status, Instant submittedAt, String textPreview) {
        @Override
        public String toString() {
            return "Item[id=" + id + ", status=" + status + "]";
        }
    }
}
