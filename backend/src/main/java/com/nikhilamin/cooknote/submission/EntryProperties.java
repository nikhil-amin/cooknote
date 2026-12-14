package com.nikhilamin.cooknote.submission;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Limits of an entry (012 FR-009, contracts/configuration.md).
 *
 * @param maxCharacters the most code points title, ingredients and method may hold together
 */
@ConfigurationProperties("cooknote.entry")
public record EntryProperties(int maxCharacters) {

    public EntryProperties {
        int most = EntryRules.TITLE_MAX + EntryRules.INGREDIENTS_MAX + EntryRules.METHOD_MAX;
        if (maxCharacters < 1_000 || maxCharacters > most) {
            throw new IllegalArgumentException("COOKNOTE_ENTRY_MAX_CHARACTERS must be from 1000 to " + most + ".");
        }
    }
}
