package com.nikhilamin.cooknote.submission.dto;

import org.jspecify.annotations.Nullable;

/** Body of {@code POST /api/v1/submissions}. Checked by the service (FR-002, research R12). */
public record SubmitRequest(@Nullable String text) {

    @Override
    public String toString() {
        return "SubmitRequest[]"; // never the text (FR-028)
    }
}
