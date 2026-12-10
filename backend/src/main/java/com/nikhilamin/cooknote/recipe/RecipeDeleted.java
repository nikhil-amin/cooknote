package com.nikhilamin.cooknote.recipe;

import java.util.UUID;

/**
 * Published inside the delete transaction, after the recipe row is gone (research R6, ADR-0011).
 * A synchronous listener runs in that transaction, so its failure rolls the deletion back.
 */
public record RecipeDeleted(UUID recipeId, UUID ownerId, UUID sourceSubmissionId) {}
