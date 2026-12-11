package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.recipe.RecipeMadePrivate;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Removes every bookmark to a recipe its owner made private, in that same transaction (006 FR-011,
 * BR-04). Deleting a recipe or an account needs no listener: the database cascades.
 */
@Component
class BookmarkCleanup {

    private final BookmarkRepository bookmarks;
    private final BookmarkEventLog events;

    BookmarkCleanup(BookmarkRepository bookmarks, BookmarkEventLog events) {
        this.bookmarks = bookmarks;
        this.events = events;
    }

    @EventListener
    void on(RecipeMadePrivate event) {
        int removed = bookmarks.deleteForRecipe(event.recipeId());
        events.recordCount(
                BookmarkEventLog.Event.BOOKMARKS_REMOVED_RECIPE_PRIVATE, event.recipeId(), event.ownerId(), removed);
    }
}
