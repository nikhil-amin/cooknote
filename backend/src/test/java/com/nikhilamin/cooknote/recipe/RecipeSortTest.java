package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The four sort orders of My Recipes (FR-003, research R2). */
class RecipeSortTest {

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "updated; UPDATED; updated_at DESC, id DESC",
                "newest; NEWEST; created_at DESC, id DESC",
                "oldest; OLDEST; created_at ASC, id ASC",
                "name; NAME; lower(name) ASC, created_at ASC, id ASC"
            })
    void eachApiValueHasItsOrder(String value, RecipeSort sort, String orderBy) {
        assertThat(RecipeSort.fromApiValue(value)).contains(sort);
        assertThat(sort.apiValue()).isEqualTo(value);
        assertThat(sort.orderBy()).isEqualTo(orderBy);
    }

    @Test
    void absentMeansRecentlyUpdated() {
        assertThat(RecipeSort.fromApiValue(null)).contains(RecipeSort.UPDATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "UPDATED", "Name", "rating", "name; DROP TABLE recipe"})
    void anythingElseIsRefused(String value) {
        assertThat(RecipeSort.fromApiValue(value)).isEmpty();
    }
}
