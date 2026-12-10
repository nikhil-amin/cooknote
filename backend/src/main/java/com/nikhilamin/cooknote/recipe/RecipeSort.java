package com.nikhilamin.cooknote.recipe;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The sort orders of My Recipes (FR-003, research R2). The SQL comes only from here, never from
 * request text. Every order ends in {@code id}, so it is total and paging never repeats or skips.
 */
public enum RecipeSort {
    UPDATED("updated", "updated_at DESC, id DESC"),
    NEWEST("newest", "created_at DESC, id DESC"),
    OLDEST("oldest", "created_at ASC, id ASC"),
    NAME("name", "lower(name) ASC, created_at ASC, id ASC");

    private final String apiValue;
    private final String orderBy;

    RecipeSort(String apiValue, String orderBy) {
        this.apiValue = apiValue;
        this.orderBy = orderBy;
    }

    public String apiValue() {
        return apiValue;
    }

    String orderBy() {
        return orderBy;
    }

    /** {@code null} (parameter absent) is the default; an unknown value is empty. */
    public static Optional<RecipeSort> fromApiValue(@Nullable String value) {
        if (value == null) {
            return Optional.of(UPDATED);
        }
        return Arrays.stream(values())
                .filter(sort -> sort.apiValue.equals(value))
                .findFirst();
    }
}
