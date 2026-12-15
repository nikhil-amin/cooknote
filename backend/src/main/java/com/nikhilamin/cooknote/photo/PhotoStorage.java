package com.nikhilamin.cooknote.photo;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Where photo files live, behind an abstraction with two implementations: {@link LocalPhotoStorage}
 * (a folder on disk, for development and tests) and {@link S3PhotoStorage} (the private bucket, in
 * production), chosen by {@code cooknote.photos.storage}. Files are grouped by owner and recipe,
 * and every name is made of server-generated UUIDs. Nothing outside that layout is ever read or
 * removed.
 */
interface PhotoStorage {

    /** A lower-case UUID, the form of every owner, recipe and photo segment in the layout. */
    String UUID_TEXT = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    /** The two stored versions of a photo. */
    enum Variant {
        DISPLAY("display"),
        THUMBNAIL("thumbnail");

        private final String pathValue;

        Variant(String pathValue) {
            this.pathValue = pathValue;
        }

        /** As it appears in addresses and file names. */
        String pathValue() {
            return pathValue;
        }

        static Optional<Variant> fromPathValue(String value) {
            return Arrays.stream(values())
                    .filter(variant -> variant.pathValue.equals(value))
                    .findFirst();
        }
    }

    /** A file that matches the layout, for the sweep. */
    record StoredFile(
            UUID ownerId, UUID recipeId, UUID photoId, Variant variant, boolean temporary, Instant modified) {}

    /** Writes both versions, each through a temporary file and an atomic move. */
    void write(UUID ownerId, UUID recipeId, UUID photoId, ProcessedPhoto photo);

    /** The bytes of one version, or empty when the file is missing. */
    Optional<byte[]> read(UUID ownerId, UUID recipeId, UUID photoId, Variant variant);

    /** Removes the photo's two files and their temporary files, if any. */
    void deletePhoto(UUID ownerId, UUID recipeId, UUID photoId);

    /** Removes every photo file of the recipe, then its folder if nothing else is in it. */
    void deleteRecipe(UUID ownerId, UUID recipeId);

    /** Removes every photo file of the owner, then the owner's folders if nothing else is in them. */
    void deleteOwner(UUID ownerId);

    /** Every file that matches the layout. */
    List<StoredFile> files();

    /** Removes one file found by {@link #files()}. */
    void delete(StoredFile file);

    /** Removes empty owner and recipe folders last changed before {@code before}; returns how many. */
    int deleteEmptyFolders(Instant before);
}
