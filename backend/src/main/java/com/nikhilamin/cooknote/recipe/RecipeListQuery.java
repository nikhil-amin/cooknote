package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A validated My Recipes request (data-model.md RecipeListQuery, FR-018, research R3). */
public record RecipeListQuery(
        UUID ownerId, @Nullable String q, @Nullable String classification, RecipeSort sort, int page, int size) {

    public static final int SEARCH_MAX = 200;
    public static final int SIZE_MAX = 50;

    /**
     * The query from request parameters; absent ones are {@code null}.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public static RecipeListQuery of(
            UUID ownerId,
            @Nullable String q,
            @Nullable String classification,
            @Nullable String sort,
            int page,
            int size) {
        List<FieldError> errors = new ArrayList<>();

        String search = q == null || q.isBlank() ? null : q.strip();
        if (search != null && RecipeContentRules.length(search) > SEARCH_MAX) {
            errors.add(new FieldError("q", RecipeContentRules.TOO_LONG, "Use at most " + SEARCH_MAX + " characters."));
        } else if (search != null && search.indexOf('\u0000') >= 0) {
            // PostgreSQL text cannot hold U+0000.
            errors.add(new FieldError("q", RecipeContentRules.INVALID, "This search text is not valid."));
        }
        if (classification != null && !RecipeContentRules.CLASSIFICATIONS.contains(classification)) {
            errors.add(new FieldError("classification", RecipeContentRules.INVALID, "Choose Veg or Non-veg."));
        }
        var order = RecipeSort.fromApiValue(sort);
        if (order.isEmpty()) {
            errors.add(new FieldError("sort", RecipeContentRules.INVALID, "Choose one of the sort options."));
        }
        if (page < 0) {
            errors.add(new FieldError("page", RecipeContentRules.OUT_OF_RANGE, "The page cannot be negative."));
        }
        if (size < 1 || size > SIZE_MAX) {
            errors.add(new FieldError(
                    "size", RecipeContentRules.OUT_OF_RANGE, "The page size must be from 1 to " + SIZE_MAX + "."));
        }

        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        return new RecipeListQuery(ownerId, search, classification, order.orElseThrow(), page, size);
    }

    @Override
    public String toString() {
        // Search text must never reach a log (FR-019).
        return "RecipeListQuery[sort=" + sort + ", page=" + page + ", size=" + size + "]";
    }
}
