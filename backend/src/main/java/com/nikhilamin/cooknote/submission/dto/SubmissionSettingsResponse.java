package com.nikhilamin.cooknote.submission.dto;

import org.jspecify.annotations.Nullable;

/**
 * What the entry form needs to know (012 contracts/submissions-api.md).
 *
 * @param maxEntryCharacters the most code points title, ingredients and method may have together
 * @param aiConfigured whether an analyzer is set up; without one, entries wait (014 FR-009)
 * @param aiProvider the name of the provider that receives the texts, or null when nobody outside does
 * @param aiLocal whether a live model on this machine or network analyses them
 */
public record SubmissionSettingsResponse(
        int maxEntryCharacters,
        boolean aiConfigured,
        @Nullable String aiProvider,
        boolean aiLocal) {}
