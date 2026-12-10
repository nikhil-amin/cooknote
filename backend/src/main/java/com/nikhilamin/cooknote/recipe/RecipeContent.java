package com.nikhilamin.cooknote.recipe;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The recipe values of a draft or of a review (data-model.md, Non-persistent models): the draft
 * fields without notes. Lists may contain {@code null} elements when they come from a request;
 * {@link RecipeContentRules} reports those.
 */
public record RecipeContent(
        @Nullable String name,
        @Nullable String classification,
        @Nullable List<Ingredient> ingredients,
        @Nullable List<String> steps,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        @Nullable String servings) {

    public record Ingredient(
            @Nullable String name,
            @Nullable String quantity,
            @Nullable String unit) {}

    @Override
    public String toString() {
        // Recipe contents must never reach a log (FR-028).
        return "RecipeContent[ingredients=" + (ingredients == null ? 0 : ingredients.size()) + ", steps="
                + (steps == null ? 0 : steps.size()) + "]";
    }
}
