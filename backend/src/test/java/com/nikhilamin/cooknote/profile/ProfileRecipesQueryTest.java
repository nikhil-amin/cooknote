package com.nikhilamin.cooknote.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A validated request for a profile's recipes (data-model.md ProfileRecipesQuery). */
class ProfileRecipesQueryTest {

    @Test
    void asksForTheFirstPageOfTwentyByDefault() {
        ProfileRecipesQuery query = ProfileRecipesQuery.of(null, null);

        assertThat(query.cursor()).isNull();
        assertThat(query.size()).isEqualTo(20);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 50})
    void acceptsSizesInRange(int size) {
        assertThat(ProfileRecipesQuery.of(null, size).size()).isEqualTo(size);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 51})
    void refusesSizesOutOfRange(int size) {
        assertThatThrownBy(() -> ProfileRecipesQuery.of(null, size))
                .isInstanceOfSatisfying(
                        ValidationFailedException.class,
                        ex -> assertThat(ex.errors())
                                .extracting(FieldError::field, FieldError::code)
                                .containsExactly(tuple("size", "OUT_OF_RANGE")));
    }

    @Test
    void decodesTheCursor() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-11T08:00:00Z"), UUID.randomUUID());

        assertThat(ProfileRecipesQuery.of(cursor.encode(), null).cursor()).isEqualTo(cursor);
    }

    @Test
    void reportsABadCursorAndSizeTogether() {
        assertThatThrownBy(() -> ProfileRecipesQuery.of("nonsense", 0))
                .isInstanceOfSatisfying(
                        ValidationFailedException.class,
                        ex -> assertThat(ex.errors())
                                .extracting(FieldError::field, FieldError::code)
                                .containsExactly(tuple("cursor", "INVALID"), tuple("size", "OUT_OF_RANGE")));
    }

    @Test
    void hasNoUserDataInItsText() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-11T08:00:00Z"), UUID.randomUUID());

        assertThat(ProfileRecipesQuery.of(cursor.encode(), 5).toString()).isEqualTo("ProfileRecipesQuery[size=5]");
    }
}
