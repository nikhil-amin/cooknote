package com.nikhilamin.cooknote.photo;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one line per photo event to the {@code cooknote.photo} logger (FR-021, research R16). The
 * only inputs are events, IDs, codes, byte sizes and counts, so image bytes, metadata, original file
 * names and recipe contents cannot be logged through it.
 */
@Component
public class PhotoEventLog {

    public static final String LOGGER_NAME = "cooknote.photo";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    public enum Event {
        PHOTO_ADDED,
        PHOTO_REPLACED,
        PHOTO_REMOVED,
        PHOTO_REJECTED,
        PHOTO_FILES_DELETE_FAILED,
        PHOTO_SWEEP
    }

    /** A photo stored, replaced or removed. */
    public void record(Event event, UUID recipeId, UUID ownerId, UUID photoId) {
        log.info("event={} recipeId={} userId={} photoId={}", event, recipeId, ownerId, photoId);
    }

    /** An upload refused with {@code code}; only its size is kept. */
    public void rejected(String code, long bytes) {
        log.info("event={} code={} bytes={}", Event.PHOTO_REJECTED, code, bytes);
    }

    /** Files that could not be removed; the sweep retries (research R11). */
    public void deleteFailed(
            String scope, UUID ownerId, @Nullable UUID recipeId, @Nullable UUID photoId, Exception ex) {
        log.warn(
                "event={} scope={} userId={} recipeId={} photoId={} exception={}",
                Event.PHOTO_FILES_DELETE_FAILED,
                scope,
                ownerId,
                recipeId,
                photoId,
                ex.getClass().getName());
    }

    public void sweep(int filesRemoved, int foldersRemoved, int filesKept) {
        log.info(
                "event={} filesRemoved={} foldersRemoved={} filesKept={}",
                Event.PHOTO_SWEEP,
                filesRemoved,
                foldersRemoved,
                filesKept);
    }
}
