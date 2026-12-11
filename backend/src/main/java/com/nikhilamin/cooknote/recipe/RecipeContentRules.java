package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The size and value rules of a recipe (spec FR-022, data-model.md recipe.*, recipe_ingredient.*,
 * recipe_step.*), shared by the draft validator and the save use case (research R1, R7). Field
 * paths follow contracts/submissions-api.md ("ingredients[2].name"). Lengths count Unicode code
 * points (research R12). Messages never repeat the value.
 */
public final class RecipeContentRules {

    public enum Mode {
        /** Analyzer output: zero ingredients allowed (the analyzer must not invent any); notes checked. */
        ANALYZER_OUTPUT,
        /** The owner's save: at least one ingredient. */
        SAVE
    }

    public static final int NAME_MAX = 200;
    public static final int INGREDIENTS_MAX = 100;
    public static final int INGREDIENT_NAME_MAX = 200;
    public static final int QUANTITY_MAX = 100;
    public static final int UNIT_MAX = 100;
    public static final int STEPS_MAX = 100;
    public static final int STEP_MAX = 2000;
    public static final int MINUTES_MAX = 10_080;
    public static final int SERVINGS_MAX = 100;
    public static final int NOTES_MAX = 20;
    public static final int NOTE_MAX = 500;

    public static final Set<String> CLASSIFICATIONS = Set.of("VEG", "NON_VEG");

    public static final String REQUIRED = FieldError.REQUIRED;
    public static final String TOO_LONG = "TOO_LONG";
    public static final String TOO_FEW = "TOO_FEW";
    public static final String TOO_MANY = "TOO_MANY";
    public static final String INVALID = FieldError.INVALID;
    public static final String OUT_OF_RANGE = "OUT_OF_RANGE";

    private RecipeContentRules() {}

    /** Every rule broken by {@code content} (and {@code notes} in analyzer mode), in field order. */
    public static List<FieldError> validate(RecipeContent content, @Nullable List<String> notes, Mode mode) {
        List<FieldError> errors = new ArrayList<>();
        requiredText(errors, "name", content.name(), NAME_MAX);

        if (isBlank(content.classification())) {
            errors.add(FieldError.required("classification"));
        } else if (!CLASSIFICATIONS.contains(content.classification())) {
            errors.add(new FieldError("classification", INVALID, "Choose Veg or Non-veg."));
        }

        List<RecipeContent.Ingredient> ingredients = content.ingredients() == null ? List.of() : content.ingredients();
        int minIngredients = mode == Mode.SAVE ? 1 : 0;
        if (ingredients.size() < minIngredients) {
            errors.add(new FieldError("ingredients", TOO_FEW, "Add at least one ingredient."));
        } else if (ingredients.size() > INGREDIENTS_MAX) {
            errors.add(new FieldError("ingredients", TOO_MANY, "Use at most " + INGREDIENTS_MAX + " ingredients."));
        }
        for (int i = 0; i < ingredients.size(); i++) {
            String path = "ingredients[" + i + "]";
            RecipeContent.Ingredient ingredient = ingredients.get(i);
            if (ingredient == null) {
                errors.add(FieldError.required(path + ".name"));
                continue;
            }
            requiredText(errors, path + ".name", ingredient.name(), INGREDIENT_NAME_MAX);
            optionalText(errors, path + ".quantity", ingredient.quantity(), QUANTITY_MAX);
            optionalText(errors, path + ".unit", ingredient.unit(), UNIT_MAX);
        }

        List<String> steps = content.steps() == null ? List.of() : content.steps();
        if (steps.isEmpty()) {
            errors.add(new FieldError("steps", TOO_FEW, "Add at least one step."));
        } else if (steps.size() > STEPS_MAX) {
            errors.add(new FieldError("steps", TOO_MANY, "Use at most " + STEPS_MAX + " steps."));
        }
        for (int i = 0; i < steps.size(); i++) {
            requiredText(errors, "steps[" + i + "]", steps.get(i), STEP_MAX);
        }

        minutes(errors, "prepMinutes", content.prepMinutes());
        minutes(errors, "cookMinutes", content.cookMinutes());
        optionalText(errors, "servings", content.servings(), SERVINGS_MAX);

        if (mode == Mode.ANALYZER_OUTPUT) {
            List<String> noteList = notes == null ? List.of() : notes;
            if (noteList.size() > NOTES_MAX) {
                errors.add(new FieldError("notes", TOO_MANY, "Use at most " + NOTES_MAX + " notes."));
            }
            for (int i = 0; i < noteList.size(); i++) {
                requiredText(errors, "notes[" + i + "]", noteList.get(i), NOTE_MAX);
            }
        }
        return errors;
    }

    /**
     * The values as they are saved: strings trimmed, empty optional strings as {@code null}
     * (contracts/submissions-api.md, Save Recipe). Required strings stay (possibly empty) so that
     * {@link #validate} reports them.
     */
    public static RecipeContent normalise(RecipeContent content) {
        List<RecipeContent.Ingredient> ingredients = content.ingredients() == null
                ? null
                : content.ingredients().stream()
                        .map(i -> i == null
                                ? null
                                : new RecipeContent.Ingredient(
                                        trim(i.name()), emptyToNull(i.quantity()), emptyToNull(i.unit())))
                        .toList();
        List<String> steps = content.steps() == null
                ? null
                : content.steps().stream().map(RecipeContentRules::trim).toList();
        return new RecipeContent(
                trim(content.name()),
                trim(content.classification()),
                ingredients,
                steps,
                content.prepMinutes(),
                content.cookMinutes(),
                emptyToNull(content.servings()));
    }

    /**
     * Reads a minutes member of a request body. A value that is not a whole number is added to
     * {@code errors} as a field problem.
     */
    public static @Nullable Integer parseMinutes(String field, @Nullable JsonNode value, List<FieldError> errors) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            errors.add(new FieldError(field, INVALID, "Enter a whole number of minutes."));
            return null;
        }
        // Too large for int is out of range; validate() reports it.
        return value.canConvertToInt() ? value.intValue() : Integer.MAX_VALUE;
    }

    /** Length in Unicode code points (research R12). */
    public static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static void requiredText(List<FieldError> errors, String field, @Nullable String value, int max) {
        if (isBlank(value)) {
            errors.add(FieldError.required(field));
        } else if (length(value) > max) {
            errors.add(tooLong(field, max));
        }
    }

    private static void optionalText(List<FieldError> errors, String field, @Nullable String value, int max) {
        if (value != null && length(value) > max) {
            errors.add(tooLong(field, max));
        }
    }

    private static void minutes(List<FieldError> errors, String field, @Nullable Integer value) {
        if (value != null && (value < 0 || value > MINUTES_MAX)) {
            errors.add(new FieldError(
                    field, OUT_OF_RANGE, "Enter a whole number of minutes from 0 to " + MINUTES_MAX + "."));
        }
    }

    private static FieldError tooLong(String field, int max) {
        return new FieldError(field, TOO_LONG, "Use at most " + max + " characters.");
    }

    private static boolean isBlank(@Nullable String value) {
        return value == null || value.isBlank();
    }

    private static @Nullable String trim(@Nullable String value) {
        return value == null ? null : value.strip();
    }

    private static @Nullable String emptyToNull(@Nullable String value) {
        String trimmed = trim(value);
        return trimmed == null || trimmed.isEmpty() ? null : trimmed;
    }
}
