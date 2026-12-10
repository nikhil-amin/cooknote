package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.ApiProblemException;
import org.springframework.http.HttpStatus;

/**
 * Recipe errors and their API codes (contracts/recipes-api.md, "Error codes added by this
 * feature"). Rendered as RFC 9457 problem details by the shared {@code ApiExceptionHandler}.
 */
public final class RecipeErrors {

    private RecipeErrors() {}

    /** 404: unknown, malformed or another user's ID; all look the same (FR-017, SC-007). */
    public static final class RecipeNotFoundException extends ApiProblemException {
        public RecipeNotFoundException() {
            super(HttpStatus.NOT_FOUND, "RECIPE_NOT_FOUND", "This recipe could not be found.");
        }
    }

    /** 409: the edit was made from an older version of the recipe (FR-012, research R5). */
    public static final class RecipeVersionConflictException extends ApiProblemException {
        public RecipeVersionConflictException() {
            super(
                    HttpStatus.CONFLICT,
                    "RECIPE_VERSION_CONFLICT",
                    "This recipe was changed somewhere else. Reload it to see the latest version.");
        }
    }
}
