package com.nikhilamin.cooknote.profile.dto;

import com.nikhilamin.cooknote.recipe.dto.PublicRecipeSummary;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A page of a profile's recipes; {@code nextCursor} is null on the last one. */
public record ProfileRecipesPage(
        List<PublicRecipeSummary> items, @Nullable String nextCursor) {

    @Override
    public String toString() {
        return "ProfileRecipesPage[items=" + items.size() + "]"; // never recipe contents
    }
}
