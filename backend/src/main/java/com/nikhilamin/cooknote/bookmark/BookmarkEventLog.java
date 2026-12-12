package com.nikhilamin.cooknote.bookmark;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one INFO line per bookmark operation to the {@code cooknote.bookmark} logger (006 FR-017,
 * research R10). The only inputs are the event, IDs and a count, so recipe names and contents
 * cannot be logged through it.
 */
@Component
public class BookmarkEventLog {

    public static final String LOGGER_NAME = "cooknote.bookmark";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    public enum Event {
        BOOKMARK_SAVED,
        BOOKMARK_ALREADY_SAVED,
        BOOKMARK_REFUSED_OWN_RECIPE,
        BOOKMARK_REFUSED_NOT_FOUND,
        BOOKMARK_REMOVED,
        /** A removal of a bookmark that was not there. */
        BOOKMARK_REMOVE_NOTHING,
        /** Every bookmark to a recipe its owner made private; the user ID is the owner's. */
        BOOKMARKS_REMOVED_RECIPE_PRIVATE
    }

    public void record(Event event, UUID recipeId, UUID userId) {
        log.info("event={} recipeId={} userId={}", event, recipeId, userId);
    }

    public void recordCount(Event event, UUID recipeId, UUID userId, int count) {
        log.info("event={} recipeId={} userId={} count={}", event, recipeId, userId, count);
    }
}
