package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeNotFoundException;
import java.util.UUID;

/** Recipe IDs as they arrive in a URL. */
public final class RecipeIds {

    private RecipeIds() {}

    /** A malformed ID cannot name a recipe: 404 like an unknown one. */
    public static UUID parse(String id) {
        try {
            UUID uuid = UUID.fromString(id);
            if (!uuid.toString().equalsIgnoreCase(id)) {
                throw new RecipeNotFoundException();
            }
            return uuid;
        } catch (IllegalArgumentException ex) {
            throw new RecipeNotFoundException();
        }
    }
}
