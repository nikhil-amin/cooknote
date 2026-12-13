package com.nikhilamin.cooknote.recipe.dto;

import com.nikhilamin.cooknote.recipe.Recipe;
import com.nikhilamin.cooknote.recipe.RecipeVisibility;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A recipe with everything its owner sees (contracts/recipes-api.md, shared response). */
public record RecipeResponse(
        UUID id,
        String name,
        String classification,
        List<Ingredient> ingredients,
        List<String> steps,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        @Nullable Integer totalMinutes,
        @Nullable String servings,
        Instant createdAt,
        Instant updatedAt,
        long version,
        RecipeVisibility visibility,
        @Nullable Instant publishedAt,
        @Nullable RecipePhoto photo) {

    public record Ingredient(
            String name,
            @Nullable String quantity,
            @Nullable String unit) {}

    /** Must be called inside the transaction that loaded the recipe (lazy collections). */
    public static RecipeResponse from(Recipe recipe, @Nullable RecipePhoto photo) {
        return new RecipeResponse(
                recipe.getId(),
                recipe.getName(),
                recipe.getClassification(),
                recipe.getIngredients().stream()
                        .map(i -> new Ingredient(i.getName(), i.getQuantity(), i.getUnit()))
                        .toList(),
                recipe.getSteps(),
                recipe.getPrepMinutes(),
                recipe.getCookMinutes(),
                recipe.totalMinutes(),
                recipe.getServings(),
                recipe.getCreatedAt(),
                recipe.getUpdatedAt(),
                recipe.getVersion(),
                recipe.getVisibility(),
                recipe.getPublishedAt(),
                photo);
    }

    @Override
    public String toString() {
        return "RecipeResponse[id=" + id + "]"; // never recipe contents (FR-019)
    }
}
