package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A validated Explore request (005 data-model.md ExploreQuery, research R8). */
public record ExploreQuery(
        @Nullable String q,
        @Nullable String classification,
        @Nullable KeysetCursor cursor,
        int size) {

    public static final int SIZE_DEFAULT = 20;
    public static final int SIZE_MAX = 50;

    /**
     * The query from request parameters; absent ones are {@code null}. Search text and
     * classification follow the same rules as My Recipes.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public static ExploreQuery of(
            @Nullable String q, @Nullable String classification, @Nullable String cursor, @Nullable Integer size) {
        List<FieldError> errors = new ArrayList<>();

        String search = q == null || q.isBlank() ? null : q.strip();
        if (search != null && RecipeContentRules.length(search) > RecipeListQuery.SEARCH_MAX) {
            errors.add(new FieldError(
                    "q", RecipeContentRules.TOO_LONG, "Use at most " + RecipeListQuery.SEARCH_MAX + " characters."));
        } else if (search != null && search.indexOf('\u0000') >= 0) {
            // PostgreSQL text cannot hold U+0000.
            errors.add(new FieldError("q", RecipeContentRules.INVALID, "This search text is not valid."));
        }
        if (classification != null && !RecipeContentRules.CLASSIFICATIONS.contains(classification)) {
            errors.add(new FieldError("classification", RecipeContentRules.INVALID, "Choose Veg or Non-veg."));
        }
        KeysetCursor after = cursor == null ? null : KeysetCursor.decode(cursor, errors);
        int pageSize = size == null ? SIZE_DEFAULT : size;
        if (pageSize < 1 || pageSize > SIZE_MAX) {
            errors.add(new FieldError(
                    "size", RecipeContentRules.OUT_OF_RANGE, "The page size must be from 1 to " + SIZE_MAX + "."));
        }

        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        return new ExploreQuery(search, classification, after, pageSize);
    }

    /** A {@code LIKE} pattern (escape character {@code \}) for names containing the search text. */
    @Nullable
    String likePattern() {
        if (q == null) {
            return null;
        }
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    @Override
    public String toString() {
        // Search text must never reach a log (FR-023).
        return "ExploreQuery[classification=" + classification + ", size=" + size + "]";
    }
}
