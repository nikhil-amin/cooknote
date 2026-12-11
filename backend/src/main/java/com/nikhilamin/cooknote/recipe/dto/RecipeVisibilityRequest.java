package com.nikhilamin.cooknote.recipe.dto;

import org.jspecify.annotations.Nullable;

/** Body of {@code PUT /api/v1/recipes/{id}/visibility} (005 contracts/recipes-api.md). */
public record RecipeVisibilityRequest(@Nullable String visibility) {

    @Override
    public String toString() {
        return "RecipeVisibilityRequest[]"; // unchecked input is never logged
    }
}
