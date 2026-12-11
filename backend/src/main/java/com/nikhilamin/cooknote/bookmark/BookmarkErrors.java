package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import org.springframework.http.HttpStatus;

/**
 * Bookmark errors and their API codes (006 contracts/bookmarks-api.md). A recipe that cannot be
 * seen is answered with the recipe capability's {@code RECIPE_NOT_FOUND}.
 */
public final class BookmarkErrors {

    private BookmarkErrors() {}

    /** 409: the caller owns the recipe, so there is nothing to bookmark (FR-001). */
    public static final class BookmarkOwnRecipeException extends ApiProblemException {
        public BookmarkOwnRecipeException() {
            super(HttpStatus.CONFLICT, "BOOKMARK_OWN_RECIPE", "You can't save your own recipe.");
        }
    }
}
