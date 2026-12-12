package com.nikhilamin.cooknote.bookmark.dto;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Whether the caller has saved a recipe, and when (006 contracts/bookmarks-api.md). The ID is text
 * so that a malformed one can be answered as "not saved".
 */
public record BookmarkState(
        String recipeId, boolean saved, @Nullable Instant savedAt) {}
