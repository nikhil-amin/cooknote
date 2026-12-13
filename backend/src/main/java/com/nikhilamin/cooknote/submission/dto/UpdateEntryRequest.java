package com.nikhilamin.cooknote.submission.dto;

import org.jspecify.annotations.Nullable;

/** The {@code entry} part of {@code PUT /api/v1/submissions/{id}} (010 contracts/submissions-api.md). */
public record UpdateEntryRequest(
        @Nullable String title,
        @Nullable String ingredients,
        @Nullable String method,
        @Nullable Integer version,
        @Nullable Boolean removePhoto) {

    @Override
    public String toString() {
        return "UpdateEntryRequest[version=" + version + "]"; // never the text (FR-021)
    }
}
