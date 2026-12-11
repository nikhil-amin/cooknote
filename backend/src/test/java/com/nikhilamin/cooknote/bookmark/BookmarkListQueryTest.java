package com.nikhilamin.cooknote.bookmark;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The parameters of the Saved list (006 contracts/bookmarks-api.md). */
class BookmarkListQueryTest {

    @Test
    void defaultsToTheFirstPageOfTwenty() {
        BookmarkListQuery query = BookmarkListQuery.of(null, null);

        assertThat(query.cursor()).isNull();
        assertThat(query.size()).isEqualTo(20);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 50})
    void acceptsTheSizeLimits(int size) {
        assertThat(BookmarkListQuery.of(null, size).size()).isEqualTo(size);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 51})
    void refusesASizeOutsideTheLimits(int size) {
        ValidationFailedException failure =
                catchThrowableOfType(ValidationFailedException.class, () -> BookmarkListQuery.of(null, size));

        assertThat(failure.errors())
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("size", "OUT_OF_RANGE"));
    }

    @Test
    void reportsABadCursorAndSizeTogether() {
        ValidationFailedException failure =
                catchThrowableOfType(ValidationFailedException.class, () -> BookmarkListQuery.of("nonsense", 0));

        assertThat(failure.errors())
                .extracting(FieldError::field, FieldError::code)
                .containsExactly(tuple("cursor", "INVALID"), tuple("size", "OUT_OF_RANGE"));
    }

    @Test
    void decodesTheCursor() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-11T08:00:00.123456Z"), UUID.randomUUID());

        assertThat(BookmarkListQuery.of(cursor.encode(), null).cursor()).isEqualTo(cursor);
    }

    @Test
    void printsNothingAboutTheUserOrTheirPosition() {
        UUID recipe = UUID.randomUUID();
        String cursor = new KeysetCursor(Instant.now(), recipe).encode();

        assertThat(BookmarkListQuery.of(cursor, 5).toString()).isEqualTo("BookmarkListQuery[size=5]");
    }
}
