package com.nikhilamin.cooknote.submission;

import org.jspecify.annotations.Nullable;

/**
 * The three texts of an entry, exactly as sent (data-model.md "EntryTexts"). Members are null only
 * before {@link EntryRules} has accepted them.
 */
public record EntryTexts(
        @Nullable String title,
        @Nullable String ingredients,
        @Nullable String method) {

    @Override
    public String toString() {
        return "EntryTexts[]"; // never the text (FR-021)
    }
}
