package com.nikhilamin.cooknote.photo;

import com.nikhilamin.cooknote.photo.PhotoStorage.StoredFile;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Removes photo files that no stored photo owns (FR-018, research R12, data-model.md invariant 5):
 * files left by a failed removal after commit, an interrupted upload or a rolled-back save. A file
 * is only considered after a grace period far longer than any upload, and only names that match the
 * storage layout are ever touched. Interval and grace period are constants, not settings
 * (Constitution II).
 */
@Component
public class PhotoSweeper {

    static final long INTERVAL_MILLIS = 60 * 60 * 1000L;
    static final long INITIAL_DELAY_MILLIS = 10 * 60 * 1000L;
    static final Duration GRACE_PERIOD = Duration.ofHours(1);

    private static final Logger log = LoggerFactory.getLogger(PhotoSweeper.class);

    private final PhotoStorage storage;
    private final PhotoRepository photos;
    private final PhotoEventLog events;
    private final PhotoStorageProperties properties;
    private final Clock clock;

    PhotoSweeper(
            PhotoStorage storage,
            PhotoRepository photos,
            PhotoEventLog events,
            PhotoStorageProperties properties,
            Clock clock) {
        this.storage = storage;
        this.photos = photos;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    /** What one sweep did. */
    public record SweepResult(int filesRemoved, int foldersRemoved, int filesKept) {}

    @Scheduled(fixedDelay = INTERVAL_MILLIS, initialDelay = INITIAL_DELAY_MILLIS)
    void scheduled() {
        if (!properties.sweepEnabled()) {
            return;
        }
        try {
            sweep(clock.instant());
        } catch (RuntimeException ex) {
            log.warn("Photo sweep failed; it runs again in an hour", ex);
        }
    }

    /** One sweep as of {@code now}; files and folders changed after {@code now} minus the grace period stay. */
    public SweepResult sweep(Instant now) {
        Instant cutoff = now.minus(GRACE_PERIOD);
        int removed = 0;
        int kept = 0;
        for (StoredFile file : storage.files()) {
            boolean orphan = file.modified().isBefore(cutoff)
                    && (file.temporary() || !photos.existsFor(file.photoId(), file.recipeId(), file.ownerId()));
            if (orphan) {
                storage.delete(file);
                removed++;
            } else {
                kept++;
            }
        }
        int folders = storage.deleteEmptyFolders(cutoff);
        events.sweep(removed, folders, kept);
        return new SweepResult(removed, folders, kept);
    }
}
