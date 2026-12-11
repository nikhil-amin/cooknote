package com.nikhilamin.cooknote.recipe;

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

/** A validated Explore request (data-model.md ExploreQuery). */
class ExploreQueryTest {

    private static void assertRefused(Runnable query, String field, String code) {
        assertThatThrownBy(query::run)
                .isInstanceOfSatisfying(
                        ValidationFailedException.class,
                        ex -> assertThat(ex.errors())
                                .extracting(FieldError::field, FieldError::code)
                                .contains(tuple(field, code)));
    }

    @Test
    void asksForTheFirstPageOfTwentyByDefault() {
        ExploreQuery query = ExploreQuery.of(null, null, null, null);

        assertThat(query.cursor()).isNull();
        assertThat(query.size()).isEqualTo(20);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 50})
    void acceptsSizesInRange(int size) {
        assertThat(ExploreQuery.of(null, null, null, size).size()).isEqualTo(size);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 51})
    void refusesSizesOutOfRange(int size) {
        assertRefused(() -> ExploreQuery.of(null, null, null, size), "size", "OUT_OF_RANGE");
    }

    @Test
    void decodesTheCursor() {
        KeysetCursor cursor = new KeysetCursor(Instant.parse("2026-12-11T08:00:00Z"), UUID.randomUUID());

        assertThat(ExploreQuery.of(null, null, cursor.encode(), null).cursor()).isEqualTo(cursor);
    }

    @Test
    void refusesABadCursor() {
        assertRefused(() -> ExploreQuery.of(null, null, "nonsense", null), "cursor", "INVALID");
    }

    private static ExploreQuery search(String q) {
        return ExploreQuery.of(q, null, null, null);
    }

    @Test
    void stripsTheSearchText() {
        assertThat(search("  Dal Tadka \t").q()).isEqualTo("Dal Tadka");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t"})
    void treatsBlankSearchTextAsNoSearch(String q) {
        assertThat(search(q).q()).isNull();
        assertThat(search(q).likePattern()).isNull();
    }

    @Test
    void allowsTwoHundredCharactersButNoMore() {
        // Counted as characters, not UTF-16 units.
        assertThat(search("🍛".repeat(200)).q()).isNotNull();
        assertRefused(() -> search("x".repeat(201)), "q", "TOO_LONG");
    }

    @Test
    void refusesTheNullCharacter() {
        assertRefused(() -> search("da\u0000l"), "q", "INVALID");
    }

    @ParameterizedTest
    @ValueSource(strings = {"VEG", "NON_VEG"})
    void acceptsBothClassifications(String classification) {
        assertThat(ExploreQuery.of(null, classification, null, null).classification())
                .isEqualTo(classification);
    }

    @ParameterizedTest
    @ValueSource(strings = {"veg", "VEGAN", ""})
    void refusesOtherClassifications(String classification) {
        assertRefused(() -> ExploreQuery.of(null, classification, null, null), "classification", "INVALID");
    }

    /** Every character of the search matches itself (research R8). */
    @Test
    void escapesTheLikeWildcards() {
        assertThat(search("50%_off\\").likePattern()).isEqualTo("%50\\%\\_off\\\\%");
        assertThat(search("dal").likePattern()).isEqualTo("%dal%");
    }

    @Test
    void keepsSearchTextOutOfLogs() {
        assertThat(search("grandmas secret").toString()).doesNotContain("grandmas");
    }
}
