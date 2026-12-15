package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.PageSize;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A validated request for a page of Saved. */
public record BookmarkListQuery(@Nullable KeysetCursor cursor, int size) {

    /**
     * The query from request parameters; absent ones are {@code null}.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public static BookmarkListQuery of(@Nullable String cursor, @Nullable Integer size) {
        List<FieldError> errors = new ArrayList<>();
        KeysetCursor after = cursor == null ? null : KeysetCursor.decode(cursor, errors);
        int pageSize = PageSize.check(size, errors);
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
