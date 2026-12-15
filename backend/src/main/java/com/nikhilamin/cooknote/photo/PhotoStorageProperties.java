package com.nikhilamin.cooknote.photo;

import java.nio.file.Path;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Photo storage settings.
 *
 * @param storage where photo files live ({@code COOKNOTE_PHOTO_STORAGE}): {@code local} (a folder
 *     on disk, the default, for development and tests) or {@code s3} (the private bucket, in
 *     production). Anything else stops startup
 * @param storageDir the folder for photo files ({@code COOKNOTE_PHOTO_STORAGE_DIR}), needed only
 *     for {@code local}; a relative path is relative to the backend's working directory. Bound as
 *     text: Spring's own text-to-path conversion reads a value as a resource location and refuses a
 *     relative one such as {@code ../data/photos}
 * @param s3 the bucket settings, needed only for {@code s3}
 * @param sweepEnabled test-only switch for the hourly orphan sweep; not in {@code .env}
 */
@ConfigurationProperties("cooknote.photos")
public record PhotoStorageProperties(
        @DefaultValue("local") String storage,
        String storageDir,
        @DefaultValue S3 s3,
        @DefaultValue("true") boolean sweepEnabled) {

    static final String STORAGE_SETTING = "COOKNOTE_PHOTO_STORAGE";
    static final String STORAGE_DIR_SETTING = "COOKNOTE_PHOTO_STORAGE_DIR";
    static final String LOCAL = "local";
    static final String S3_STORAGE = "s3";

    private static final Set<String> KINDS = Set.of(LOCAL, S3_STORAGE);

    /**
     * The bucket in production ({@code COOKNOTE_S3_BUCKET}, {@code COOKNOTE_S3_REGION}). The
     * endpoint ({@code COOKNOTE_S3_ENDPOINT}) is for tests against a local S3 look-alike only.
     */
    public record S3(String bucket, String region, String endpoint) {

        static final S3 NONE = new S3(null, null, null);

        public boolean hasEndpoint() {
            return endpoint != null && !endpoint.isBlank();
        }
    }

    @ConstructorBinding
    public PhotoStorageProperties {
        storage = storage == null ? LOCAL : storage.trim();
        if (!KINDS.contains(storage)) {
            throw new IllegalArgumentException(STORAGE_SETTING + " must be local or s3, not \"" + storage + "\".");
        }
        if (s3 == null) {
            s3 = S3.NONE;
        }
        if (LOCAL.equals(storage) && (storageDir == null || storageDir.isBlank())) {
            throw new IllegalArgumentException(STORAGE_DIR_SETTING + " must name a folder for recipe photos.");
        }
        if (S3_STORAGE.equals(storage)) {
            if (s3.bucket() == null || s3.bucket().isBlank()) {
                throw new IllegalArgumentException(
                        "COOKNOTE_S3_BUCKET must name the bucket when " + STORAGE_SETTING + " is s3.");
            }
            if (s3.region() == null || s3.region().isBlank()) {
                throw new IllegalArgumentException(
                        "COOKNOTE_S3_REGION must name the bucket's Region when " + STORAGE_SETTING + " is s3.");
            }
        }
    }

    /** Local storage in the given folder (development and tests). */
    public PhotoStorageProperties(String storageDir, boolean sweepEnabled) {
        this(LOCAL, storageDir, S3.NONE, sweepEnabled);
    }

    public boolean isLocal() {
        return LOCAL.equals(storage);
    }

    public boolean isS3() {
        return S3_STORAGE.equals(storage);
    }

    /** The storage folder as an absolute, normalised path ({@code local} only). */
    public Path root() {
        if (!isLocal()) {
            throw new IllegalStateException("Photos are not stored in a folder when " + STORAGE_SETTING + " is s3.");
        }
        return Path.of(storageDir).toAbsolutePath().normalize();
    }
}
