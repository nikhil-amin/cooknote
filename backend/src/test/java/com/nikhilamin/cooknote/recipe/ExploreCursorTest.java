package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Explore paging cursor (data-model.md ExploreCursor, research R7). */
class ExploreCursorTest {

    private static final UUID ID = UUID.fromString("0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c");

    private static String encoded(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void survivesARoundTripToTheMicrosecond() {
        ExploreCursor cursor = new ExploreCursor(Instant.parse("2026-12-11T08:00:00.123456Z"), ID);
        List<FieldError> errors = new ArrayList<>();

        assertThat(cursor.encode()).matches("[A-Za-z0-9_-]+");
        assertThat(ExploreCursor.decode(cursor.encode(), errors)).isEqualTo(cursor);
        assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "not base64!",
                "abc=def",
            })
    void refusesTextThatIsNotBase64Url(String text) {
        assertInvalid(text);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "1765440000000000",
                "1765440000000000-0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
                "soon.0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
                "-5.0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
                "999999999999999999999999.0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c",
                "1765440000000000.not-a-uuid",
                "1765440000000000.1-2-3-4-5",
                "1765440000000000.",
                ".0b9e2a3b-0d4e-4f5a-8b6c-7d8e9f0a1b2c"
            })
    void refusesAnythingElseInside(String content) {
        assertInvalid(encoded(content));
    }

    private static void assertInvalid(String text) {
        List<FieldError> errors = new ArrayList<>();

        assertThat(ExploreCursor.decode(text, errors)).isNull();
        assertThat(errors).extracting(FieldError::field, FieldError::code).containsExactly(tuple("cursor", "INVALID"));
    }
}
