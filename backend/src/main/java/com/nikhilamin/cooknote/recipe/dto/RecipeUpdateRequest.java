package com.nikhilamin.cooknote.recipe.dto;

import com.nikhilamin.cooknote.recipe.RecipeContent;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Body of {@code PUT /api/v1/recipes/{id}}: the full recipe content plus the version that was
 * loaded (contracts/recipes-api.md). Unknown members are ignored. Minutes are read as JSON so
 * that a non-whole number is reported as a field error, not a parse error.
 */
public record RecipeUpdateRequest(
        @Nullable String name,
        @Nullable String classification,
        @Nullable List<IngredientRequest> ingredients,
        @Nullable List<String> steps,
        @Nullable JsonNode prepMinutes,
        @Nullable JsonNode cookMinutes,
        @Nullable String servings,
        @Nullable Long version) {

    public record IngredientRequest(
            @Nullable String name,
            @Nullable String quantity,
            @Nullable String unit) {}

    /** The new content; minutes that are not whole numbers are added to {@code errors}. */
    public RecipeContent toContent(List<FieldError> errors) {
        return new RecipeContent(
                name,
                classification,
                ingredients == null
                        ? null
                        : ingredients.stream()
                                .map(i -> i == null
                                        ? null
                                        : new RecipeContent.Ingredient(i.name(), i.quantity(), i.unit()))
                                .toList(),
                steps,
                RecipeContentRules.parseMinutes("prepMinutes", prepMinutes, errors),
                RecipeContentRules.parseMinutes("cookMinutes", cookMinutes, errors),
                servings);
    }

    @Override
    public String toString() {
        return "RecipeUpdateRequest[]"; // never recipe contents (FR-019)
    }
}
