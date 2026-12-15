package com.nikhilamin.cooknote.shared.web;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** Page-size rules shared by the paged list endpoints. */
public final class PageSize {

    public static final int DEFAULT = 20;
    public static final int MAX = 50;

    private PageSize() {}

    /** Returns the size to use (the default when none was given) and records an error if it is out of range. */
    public static int check(@Nullable Integer size, List<FieldError> errors) {
        int pageSize = size == null ? DEFAULT : size;
        if (pageSize < 1 || pageSize > MAX) {
            errors.add(new FieldError("size", "OUT_OF_RANGE", "The page size must be from 1 to " + MAX + "."));
        }
        return pageSize;
    }
}
