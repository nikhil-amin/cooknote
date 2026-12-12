package com.nikhilamin.cooknote.recipe;

import java.util.UUID;

/**
 * Published inside the make-private transaction, after the visibility update, only when the recipe
 * was public (006 research R4, ADR-0011). A synchronous listener runs in that transaction, so its
 * failure keeps the recipe public.
 */
public record RecipeMadePrivate(UUID recipeId, UUID ownerId) {}
