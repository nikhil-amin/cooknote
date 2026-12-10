package com.nikhilamin.cooknote.recipe;

import com.nikhilamin.cooknote.shared.web.FieldError;
import com.nikhilamin.cooknote.shared.web.ValidationFailedException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Recipe use cases. In this feature a recipe is only created, by the owner's save of a reviewed
 * draft (FR-023, FR-024); the submission capability calls this inside its save transaction.
 */
@Service
public class RecipeService {

    private final RecipeRepository recipes;

    public RecipeService(RecipeRepository recipes) {
        this.recipes = recipes;
    }

    /**
     * Validates the reviewed values (FR-022), normalises them (trimmed, empty optional values as
     * null) and stores the recipe. Joins the caller's transaction; a validation failure rolls it
     * back, so nothing is saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Recipe createFromReview(UUID ownerId, UUID submissionId, RecipeContent reviewed, Instant now) {
        RecipeContent content = RecipeContentRules.normalise(reviewed);
        List<FieldError> errors = RecipeContentRules.validate(content, null, RecipeContentRules.Mode.SAVE);
        if (!errors.isEmpty()) {
            throw new ValidationFailedException(errors);
        }
        return recipes.saveAndFlush(Recipe.create(ownerId, submissionId, content, now));
    }
}
