package com.nikhilamin.cooknote.recipe.dto;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of Explore; {@code nextCursor} is null on the last one. */
public record ExplorePage(
        List<PublicRecipeSummary> items, @Nullable String nextCursor) {}
