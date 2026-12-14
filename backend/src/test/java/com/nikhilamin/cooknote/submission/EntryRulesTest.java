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
        return EntryRules.check(new EntryTexts(title, ingredients, method), Integer.MAX_VALUE);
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

    @Test
    void theThreeTextsTogetherStayWithinTheTotalCountedInCodePoints() {
        String tomato = "\uD83C\uDF45";
        EntryTexts atLimit = new EntryTexts(tomato.repeat(10), "a".repeat(5), "b".repeat(5));
        assertThat(EntryRules.check(atLimit, 20)).isEmpty();

        EntryTexts over = new EntryTexts("t".repeat(45), "i".repeat(5_000), "m".repeat(7_300));
        assertThat(EntryRules.check(over, 12_000))
                .containsExactly(
                        new FieldError("entry", "TOO_LONG", "Use at most 12,000 characters in total (now 12,345)."));
    }

    @Test
    void theTotalIsReportedTogetherWithTheFieldErrors() {
        EntryTexts texts = new EntryTexts(" ", "i".repeat(30), "m");

        assertThat(EntryRules.check(texts, 20)).extracting(FieldError::field).containsExactly("title", "entry");
    }
}
