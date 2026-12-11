package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.FieldError;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Who can see a recipe (BR-03). The API and the database use the same words. */
public enum RecipeVisibility {
    PRIVATE,
    PUBLIC;

    /**
     * The value named exactly by {@code value}; otherwise {@code null}, after adding a {@code
     * visibility} field error to {@code errors}.
     */
    static @Nullable RecipeVisibility parse(@Nullable String value, List<FieldError> errors) {
        if (value == null) {
            errors.add(FieldError.required("visibility"));
            return null;
        }
        for (RecipeVisibility visibility : values()) {
            if (visibility.name().equals(value)) {
                return visibility;
            }
        }
        errors.add(new FieldError("visibility", RecipeContentRules.INVALID, "Choose Public or Private."));
        return null;
    }
}
