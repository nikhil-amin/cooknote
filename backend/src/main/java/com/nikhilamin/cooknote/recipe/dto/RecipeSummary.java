package com.nikhilamin.cooknote.recipe.dto;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One card of My Recipes (contracts/recipes-api.md). */
public record RecipeSummary(
        UUID id,
        String name,
        String classification,
        @Nullable Integer totalMinutes,
        Instant updatedAt) {

    @Override
    public String toString() {
        return "RecipeSummary[id=" + id + "]"; // never recipe contents (FR-019)
    }
}
