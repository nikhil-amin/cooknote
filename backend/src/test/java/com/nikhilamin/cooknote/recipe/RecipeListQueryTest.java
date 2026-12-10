package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Validation of the My Recipes query parameters (FR-018, contracts/recipes-api.md). */
class RecipeListQueryTest {

    private static final UUID OWNER = UUID.randomUUID();

    private static RecipeListQuery query(String q, String classification, String sort, int page, int size) {
        return RecipeListQuery.of(OWNER, q, classification, sort, page, size);
    }

    private static void assertRefused(
            String q, String classification, String sort, int page, int size, String field, String code) {
        ValidationFailedException ex =
                catchThrowableOfType(ValidationFailedException.class, () -> query(q, classification, sort, page, size));
        assertThat(ex).isNotNull();
        assertThat(ex.errors()).extracting(FieldError::field, FieldError::code).containsExactly(tuple(field, code));
    }

    @Test
    void defaultsMeanEverythingMostRecentlyUpdatedFirst() {
        RecipeListQuery query = query(null, null, null, 0, 20);

        assertThat(query.ownerId()).isEqualTo(OWNER);
        assertThat(query.q()).isNull();
        assertThat(query.classification()).isNull();
        assertThat(query.sort()).isEqualTo(RecipeSort.UPDATED);
    }

    @Test
    void searchTextIsStrippedAndBlankMeansNoSearch() {
        assertThat(query("  butter  ", null, null, 0, 20).q()).isEqualTo("butter");
        assertThat(query("   ", null, null, 0, 20).q()).isNull();
        assertThat(query("", null, null, 0, 20).q()).isNull();
    }

    @Test
    void searchLengthIsCountedInCodePoints() {
        String twoHundred = "🍅".repeat(200);

        assertThat(query(twoHundred, null, null, 0, 20).q()).isEqualTo(twoHundred);
        assertRefused(twoHundred + "a", null, null, 0, 20, "q", "TOO_LONG");
    }

    @Test
    void searchTextCannotContainNul() {
        assertRefused("a\u0000b", null, null, 0, 20, "q", "INVALID");
    }

    @ParameterizedTest
    @ValueSource(strings = {"VEG", "NON_VEG"})
    void bothClassificationsAreAccepted(String classification) {
        assertThat(query(null, classification, null, 0, 20).classification()).isEqualTo(classification);
    }

    @ParameterizedTest
    @ValueSource(strings = {"veg", "VEGAN", ""})
    void otherClassificationsAreRefused(String classification) {
        assertRefused(null, classification, null, 0, 20, "classification", "INVALID");
    }

    @Test
    void unknownSortIsRefused() {
        assertRefused(null, null, "rating", 0, 20, "sort", "INVALID");
    }

    @ParameterizedTest
    @CsvSource({"-1, 20, page", "0, 0, size", "0, 51, size"})
    void pagingIsBounded(int page, int size, String field) {
        assertRefused(null, null, null, page, size, field, "OUT_OF_RANGE");
    }

    @Test
    void pagingBoundsThemselvesAreAccepted() {
        assertThat(query(null, null, null, 0, 1).size()).isEqualTo(1);
        assertThat(query(null, null, null, 7, 50).page()).isEqualTo(7);
    }
}
