package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.recipe.RecipeContent;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A validated analyzer result offered for review (data-model.md, Non-persistent models). Same
 * shape as the analyzer output schema and as stored in {@code submission.draft}.
 */
public record Draft(
        String name,
        String classification,
        List<Ingredient> ingredients,
        List<String> steps,
        @Nullable Integer prepMinutes,
        @Nullable Integer cookMinutes,
        @Nullable String servings,
        List<String> notes) {

    public Draft {
        ingredients = List.copyOf(ingredients);
        steps = List.copyOf(steps);
        notes = List.copyOf(notes);
    }

    public record Ingredient(
            String name,
            @Nullable String quantity,
            @Nullable String unit) {}

    /** The recipe values of this draft; notes are a review aid and never saved (FR-022). */
    public RecipeContent toRecipeContent() {
        return new RecipeContent(
                name,
                classification,
                ingredients.stream()
                        .map(i -> new RecipeContent.Ingredient(i.name(), i.quantity(), i.unit()))
                        .toList(),
                steps,
                prepMinutes,
                cookMinutes,
                servings);
    }

    @Override
    public String toString() {
        // Drafts are user content and must never reach a log (FR-028).
        return "Draft[ingredients=" + ingredients.size() + ", steps=" + steps.size() + "]";
    }
}
