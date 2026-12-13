package com.nikhilamin.cooknote.photo.dto;

import com.nikhilamin.cooknote.recipe.dto.RecipePhoto;
import java.time.Instant;

/** Answer of {@code PUT /api/v1/recipes/{id}/photo} (contracts/photos-api.md). */
public record PhotoChangeResponse(RecipePhoto photo, Instant updatedAt) {}
