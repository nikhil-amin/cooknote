package com.nikhilamin.cooknote.submission.dto;

import org.jspecify.annotations.Nullable;

/**
 * What the entry form needs to know (012 contracts/submissions-api.md).
 *
 * @param maxEntryCharacters the most code points title, ingredients and method may have together
 * @param aiProvider who receives the texts, or null when nobody outside does
 */
public record SubmissionSettingsResponse(
        int maxEntryCharacters, @Nullable String aiProvider) {}
