package com.nikhilamin.cooknote.recipe.dto;

import java.util.List;

/** A page of the owner's recipes (contracts/recipes-api.md, FR-004). */
public record RecipePage(List<RecipeSummary> items, int page, int size, boolean hasMore) {}
