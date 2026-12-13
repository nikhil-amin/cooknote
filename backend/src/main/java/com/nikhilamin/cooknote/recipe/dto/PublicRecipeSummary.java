package com.nikhilamin.cooknote.recipe.dto;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One card of Explore (005 contracts/public-recipes-api.md). */
public record PublicRecipeSummary(
        UUID id,
        String name,
        String classification,
        @Nullable Integer totalMinutes,
        String creatorUsername,
        @Nullable RecipePhoto photo) {

    @Override
    public String toString() {
        return "PublicRecipeSummary[id=" + id + "]"; // never recipe contents
    }
}
