package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.recipe.RecipeContentRules;
import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What the texts of an entry must be (010 contracts/submissions-api.md "Entry fields"): each
 * required, not blank, within its length in code points, and storable. All problems are reported
 * together. Texts are never trimmed.
 */
public final class EntryRules {

    public static final int TITLE_MAX = 200;
    public static final int INGREDIENTS_MAX = 5_000;
    public static final int METHOD_MAX = 10_000;

    static final String TEXT_INVALID = "TEXT_INVALID";

    private EntryRules() {}

    public static List<FieldError> check(EntryTexts texts) {
        List<FieldError> errors = new ArrayList<>();
        check(errors, "title", texts.title(), TITLE_MAX, "Add a title.");
        check(errors, "ingredients", texts.ingredients(), INGREDIENTS_MAX, "Add the ingredients.");
        check(errors, "method", texts.method(), METHOD_MAX, "Add the method.");
        return errors;
    }

    /** @throws ValidationFailedException naming every field with a problem */
    public static void require(EntryTexts texts) {
        List<FieldError> errors = check(texts);
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
    }

    private static void check(
            List<FieldError> errors, String field, @Nullable String value, int max, String requiredMessage) {
        if (value == null || value.isBlank()) {
            errors.add(new FieldError(field, FieldError.REQUIRED, requiredMessage));
        } else if (value.codePoints()
                .anyMatch(cp -> cp == 0 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))) {
            errors.add(new FieldError(field, TEXT_INVALID, "This text contains a character that cannot be stored."));
        } else if (RecipeContentRules.length(value) > max) {
            errors.add(new FieldError(
                    field, RecipeContentRules.TOO_LONG, "Use at most " + String.format("%,d", max) + " characters."));
        }
    }
}
