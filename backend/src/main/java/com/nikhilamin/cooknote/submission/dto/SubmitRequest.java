package com.nikhilamin.cooknote.submission.dto;

import org.jspecify.annotations.Nullable;

/** Body, or {@code entry} part, of {@code POST /api/v1/submissions}. Checked by {@code EntryRules}. */
public record SubmitRequest(
        @Nullable String title,
        @Nullable String ingredients,
        @Nullable String method) {

    @Override
    public String toString() {
        return "SubmitRequest[]"; // never the text (FR-021)
    }
}
