package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A validated request for a page of Saved (006 contracts/bookmarks-api.md). */
public record BookmarkListQuery(@Nullable KeysetCursor cursor, int size) {

    public static final int SIZE_DEFAULT = 20;
    public static final int SIZE_MAX = 50;

    /**
     * The query from request parameters; absent ones are {@code null}.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public static BookmarkListQuery of(@Nullable String cursor, @Nullable Integer size) {
        List<FieldError> errors = new ArrayList<>();
        KeysetCursor after = cursor == null ? null : KeysetCursor.decode(cursor, errors);
        int pageSize = size == null ? SIZE_DEFAULT : size;
        if (pageSize < 1 || pageSize > SIZE_MAX) {
            errors.add(new FieldError(
                    "size", RecipeContentRules.OUT_OF_RANGE, "The page size must be from 1 to " + SIZE_MAX + "."));
        }
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        return new BookmarkListQuery(after, pageSize);
    }

    @Override
    public String toString() {
        // The cursor names a recipe the user saved; it stays out of logs.
        return "BookmarkListQuery[size=" + size + "]";
    }
}
