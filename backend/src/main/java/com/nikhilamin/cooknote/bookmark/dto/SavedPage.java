package com.nikhilamin.cooknote.bookmark.dto;

import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of Saved, in the Explore card shape; {@code nextCursor} is null on the last one. */
public record SavedPage(
        List<PublicRecipeSummary> items, @Nullable String nextCursor) {}
