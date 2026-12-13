package com.nikhilamin.cooknote.photo;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Photo storage settings (contracts/photos-api.md "Configuration added", research R6, R12).
 *
 * @param storageDir the folder for photo files ({@code COOKNOTE_PHOTO_STORAGE_DIR}); a relative
 *     path is relative to the backend's working directory. Bound as text: Spring's own text-to-path
 *     conversion reads a value as a resource location and refuses a relative one such as
 *     {@code ../data/photos}
 * @param sweepEnabled test-only switch for the hourly orphan sweep; not in {@code .env}
 */
@ConfigurationProperties("cooknote.photos")
public record PhotoStorageProperties(
        String storageDir, @DefaultValue("true") boolean sweepEnabled) {

    static final String STORAGE_DIR_SETTING = "COOKNOTE_PHOTO_STORAGE_DIR";

    public PhotoStorageProperties {
        if (storageDir == null || storageDir.isBlank()) {
            throw new IllegalArgumentException(STORAGE_DIR_SETTING + " must name a folder for recipe photos.");
        }
    }

    /** The storage folder as an absolute, normalised path. */
    public Path root() {
        return Path.of(storageDir).toAbsolutePath().normalize();
    }
}
