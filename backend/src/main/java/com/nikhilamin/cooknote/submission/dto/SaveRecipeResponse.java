package com.nikhilamin.cooknote.submission.dto;

import java.util.UUID;

/** Answer of a successful save (contracts/submissions-api.md). */
public record SaveRecipeResponse(UUID recipeId, SubmissionResponse submission) {}
