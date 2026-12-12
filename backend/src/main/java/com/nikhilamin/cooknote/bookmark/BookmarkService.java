package com.nikhilamin.cooknote.bookmark;

import com.nikhilamin.cooknote.bookmark.BookmarkErrors.BookmarkOwnRecipeException;
import com.nikhilamin.cooknote.bookmark.BookmarkEventLog.Event;
import com.nikhilamin.cooknote.bookmark.BookmarkRepository.LockedRecipe;
import com.nikhilamin.cooknote.bookmark.BookmarkRepository.SavedRow;
import com.nikhilamin.cooknote.bookmark.dto.BookmarkState;
import com.nikhilamin.cooknote.bookmark.dto.SavedPage;
import com.nikhilamin.cooknote.recipe.RecipeErrors.RecipeNotFoundException;
import com.nikhilamin.cooknote.recipe.RecipeVisibility;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A user's saved recipes: references to other users' public recipes (006 FR-001–FR-008). Every
 * method acts on the given user's bookmarks only.
 */
@Service
public class BookmarkService {

    private final BookmarkRepository bookmarks;
    private final BookmarkEventLog events;
    private final Clock clock;
    private final TransactionTemplate transaction;

    BookmarkService(
            BookmarkRepository bookmarks,
            BookmarkEventLog events,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.bookmarks = bookmarks;
        this.events = events;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    private record SaveOutcome(Event event, @Nullable Instant savedAt) {}

    /**
     * Saves the recipe for the user; saving it again changes nothing. One transaction that locks
     * the recipe, so it cannot become private or be deleted between the check and the insert
     * (ADR-0011, research R3).
     */
    public BookmarkState save(UUID userId, UUID recipeId) {
        SaveOutcome outcome = transaction.execute(status -> applySave(userId, recipeId));
        events.record(outcome.event(), recipeId, userId);
        return switch (outcome.event()) {
            case BOOKMARK_REFUSED_NOT_FOUND -> throw new RecipeNotFoundException();
            case BOOKMARK_REFUSED_OWN_RECIPE -> throw new BookmarkOwnRecipeException();
            default -> new BookmarkState(recipeId.toString(), true, outcome.savedAt());
        };
    }

    private SaveOutcome applySave(UUID userId, UUID recipeId) {
        LockedRecipe recipe = bookmarks.lockRecipe(recipeId).orElse(null);
        // The owner is checked first: they may know about their own private recipe.
        if (recipe != null && recipe.ownerId().equals(userId)) {
            return new SaveOutcome(Event.BOOKMARK_REFUSED_OWN_RECIPE, null);
        }
        if (recipe == null || recipe.visibility() != RecipeVisibility.PUBLIC) {
            return new SaveOutcome(Event.BOOKMARK_REFUSED_NOT_FOUND, null);
        }
        boolean added = bookmarks.insertIfAbsent(userId, recipeId, clock.instant());
        return new SaveOutcome(
                added ? Event.BOOKMARK_SAVED : Event.BOOKMARK_ALREADY_SAVED,
                bookmarks.savedAt(userId, recipeId).orElseThrow());
    }

    /** Removes the user's bookmark, if there is one, whatever the recipe's visibility (research R9). */
    public void remove(UUID userId, UUID recipeId) {
        boolean removed = transaction.execute(status -> bookmarks.delete(userId, recipeId));
        events.record(removed ? Event.BOOKMARK_REMOVED : Event.BOOKMARK_REMOVE_NOTHING, recipeId, userId);
    }

    @Transactional(readOnly = true)
    public BookmarkState state(UUID userId, UUID recipeId) {
        Instant savedAt = bookmarks.savedAt(userId, recipeId).orElse(null);
        return new BookmarkState(recipeId.toString(), savedAt != null, savedAt);
    }

    /** One page of Saved, newest saved first (FR-006, FR-008). */
    @Transactional(readOnly = true)
    public SavedPage list(UUID userId, BookmarkListQuery query) {
        List<SavedRow> rows = bookmarks.page(userId, query.cursor(), query.size() + 1);
        boolean hasMore = rows.size() > query.size();
        List<SavedRow> page = hasMore ? rows.subList(0, query.size()) : rows;
        String nextCursor = null;
        if (hasMore) {
            SavedRow last = page.getLast();
            nextCursor = new KeysetCursor(last.savedAt(), last.card().id()).encode();
        }
        return new SavedPage(page.stream().map(SavedRow::card).toList(), nextCursor);
    }
}
