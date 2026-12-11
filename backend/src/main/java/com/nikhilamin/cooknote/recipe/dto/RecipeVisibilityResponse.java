package com.nikhilamin.cooknote.recipe.dto;

import com.nikhilamin.cooknote.recipe.RecipeVisibility;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A recipe's visibility after a change (005 contracts/recipes-api.md). */
public record RecipeVisibilityResponse(
        UUID id, RecipeVisibility visibility, @Nullable Instant publishedAt) {

    @Override
    public String toString() {
        return "RecipeVisibilityResponse[id=" + id + "]";
    }
}
