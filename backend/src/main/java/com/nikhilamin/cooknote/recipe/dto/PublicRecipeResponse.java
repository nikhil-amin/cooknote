package com.nikhilamin.cooknote.recipe.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A public recipe as anyone sees it (005 contracts/public-recipes-api.md). It has no place for the
 * owner ID, version, edit times or source submission, so they cannot leak (FR-009).
 */
public record PublicRecipeResponse(
        UUID id,
        String name,
        String classification,
        List<RecipeResponse.Ingredient> ingredients,
        List<String> steps,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        @Nullable Integer totalMinutes,
        @Nullable String servings,
        String creatorUsername,
        Instant publishedAt,
        @Nullable RecipePhoto photo) {

    @Override
    public String toString() {
        return "PublicRecipeResponse[id=" + id + "]"; // never recipe contents
    }
}
