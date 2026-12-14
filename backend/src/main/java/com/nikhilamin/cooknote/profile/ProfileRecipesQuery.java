package com.nikhilamin.cooknote.profile;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.shared.web.PageSize;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A validated request for a profile's recipes. */
public record ProfileRecipesQuery(@Nullable KeysetCursor cursor, int size) {

    /**
     * The query from request parameters; absent ones are {@code null}.
     *
     * @throws ValidationFailedException naming every invalid parameter
     */
    public static ProfileRecipesQuery of(@Nullable String cursor, @Nullable Integer size) {
        List<FieldError> errors = new ArrayList<>();

        KeysetCursor after = cursor == null ? null : KeysetCursor.decode(cursor, errors);
        int pageSize = PageSize.check(size, errors);

        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        return new ProfileRecipesQuery(after, pageSize);
    }

    @Override
    public String toString() {
        return "ProfileRecipesQuery[size=" + size + "]";
    }
}
