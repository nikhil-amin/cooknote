package com.nikhilamin.cooknote.recipe;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one INFO line per recipe change to the {@code cooknote.recipe} logger (FR-019, research
 * R9). The only inputs are the event and IDs, so names, contents and search text cannot be logged
 * through it.
 */
@Component
public class RecipeEventLog {

    public static final String LOGGER_NAME = "cooknote.recipe";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    public enum Event {
        RECIPE_UPDATED,
        RECIPE_UPDATE_CONFLICT,
        RECIPE_DELETED,
        RECIPE_PUBLISHED,
        RECIPE_MADE_PRIVATE,
        /** A request for the visibility the recipe already had. */
        RECIPE_VISIBILITY_UNCHANGED
    }

    public void record(Event event, UUID recipeId, UUID userId) {
        log.info("event={} recipeId={} userId={}", event, recipeId, userId);
    }
}
