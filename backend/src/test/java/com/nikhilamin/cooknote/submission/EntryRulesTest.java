package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 010 contracts/submissions-api.md "Entry fields"; data-model.md "EntryTexts". */
class EntryRulesTest {

    private static final String EMOJI = "🍅";

    private static List<FieldError> check(String title, String ingredients, String method) {
        return EntryRules.check(new EntryTexts(title, ingredients, method));
    }

    @Test
    void acceptsTextsAtTheirLimitsCountedInCodePoints() {
        assertThat(check(EMOJI.repeat(200), EMOJI.repeat(5_000), EMOJI.repeat(10_000)))
                .isEmpty();
    }

    @Test
    void namesEveryFieldThatIsMissingOrBlank() {
        assertThat(check(null, "", " \n "))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(
                        tuple("title", "REQUIRED"), tuple("ingredients", "REQUIRED"), tuple("method", "REQUIRED"));
    }

    @Test
    void namesEveryFieldOverItsLimit() {
        assertThat(check("a".repeat(201), "a".repeat(5_001), "a".repeat(10_001)))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(
                        tuple("title", "TOO_LONG"), tuple("ingredients", "TOO_LONG"), tuple("method", "TOO_LONG"));
    }

    @Test
    void refusesCharactersThatCannotBeStored() {
        assertThat(check("a\u0000b", "lone " + Character.MIN_SURROGATE, "Boil."))
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("title", "TEXT_INVALID"), tuple("ingredients", "TEXT_INVALID"));
    }

    @Test
    void neverShowsTheTextsWhenPrinted() {
        assertThat(new EntryTexts("secret", "secret", "secret")).hasToString("EntryTexts[]");
    }
}
