package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.account.AccountDeleted;
import com.nikhilamin.cooknote.recipe.RecipeDeleted;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Removes photo files only once the database change that frees them is final (data-model.md
 * "Events", research R11, ADR-0011): after commit for replaced, removed and deleted photos, after
 * rollback for files written by a change that did not happen. A failure is logged and never reaches
 * the caller; the hourly sweep removes what is left (research R12).
 */
@Component
class PhotoFileCleanup {

    private final PhotoStorage storage;
    private final PhotoEventLog events;

    PhotoFileCleanup(PhotoStorage storage, PhotoEventLog events) {
        this.storage = storage;
        this.events = events;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_ROLLBACK)
    void on(PhotoFilesWritten written) {
        try {
            storage.deletePhoto(written.ownerId(), written.recipeId(), written.photoId());
        } catch (RuntimeException ex) {
            events.deleteFailed("photo", written.ownerId(), written.recipeId(), written.photoId(), ex);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(PhotoFilesReleased released) {
        try {
            storage.deletePhoto(released.ownerId(), released.recipeId(), released.photoId());
        } catch (RuntimeException ex) {
            events.deleteFailed("photo", released.ownerId(), released.recipeId(), released.photoId(), ex);
        }
    }

    /** The row went with the recipe by cascade (FR-016). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(RecipeDeleted deleted) {
        try {
            storage.deleteRecipe(deleted.ownerId(), deleted.recipeId());
        } catch (RuntimeException ex) {
            events.deleteFailed("recipe", deleted.ownerId(), deleted.recipeId(), null, ex);
        }
    }

    /** The rows went with the account's recipes by cascade (FR-017). */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(AccountDeleted deleted) {
        try {
            storage.deleteOwner(deleted.userId());
        } catch (RuntimeException ex) {
            events.deleteFailed("account", deleted.userId(), null, null, ex);
        }
    }
}
