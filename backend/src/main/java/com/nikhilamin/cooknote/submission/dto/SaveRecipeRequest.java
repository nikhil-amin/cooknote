package com.nikhilamin.cooknote.submission.dto;

import com.nikhilamin.cooknote.recipe.RecipeContent;
import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * Body of {@code POST /api/v1/submissions/{id}/recipe}: the reviewed draft without notes
 * (contracts/submissions-api.md). Unknown members, including {@code notes}, are ignored. Minutes
 * are read as JSON so that a non-whole number is reported as a field error, not a parse error.
 */
public record SaveRecipeRequest(
        @Nullable String name,
        @Nullable String classification,
        @Nullable List<IngredientRequest> ingredients,
        @Nullable List<String> steps,
        @Nullable JsonNode prepMinutes,
        @Nullable JsonNode cookMinutes,
        @Nullable String servings) {

    public record IngredientRequest(
            @Nullable String name,
            @Nullable String quantity,
            @Nullable String unit) {}

    /** The content to save; minutes that are not whole numbers are added to {@code errors}. */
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
                minutes("prepMinutes", prepMinutes, errors),
                minutes("cookMinutes", cookMinutes, errors),
                servings);
    }

    private static @Nullable Integer minutes(String field, @Nullable JsonNode value, List<FieldError> errors) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            errors.add(new FieldError(field, RecipeContentRules.INVALID, "Enter a whole number of minutes."));
            return null;
        }
        // Too large for int is out of range; the rules report it.
        return value.canConvertToInt() ? value.intValue() : Integer.MAX_VALUE;
    }

    @Override
    public String toString() {
        return "SaveRecipeRequest[]"; // never recipe contents (FR-028)
    }
}
