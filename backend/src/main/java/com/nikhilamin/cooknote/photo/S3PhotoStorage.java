package com.nikhilamin.cooknote.photo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsResponse;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Object;

/**
 * Photo files in the private S3 bucket, under the same layout as on disk with one prefix:
 *
 * <pre>
 * photos/{ownerId}/{recipeId}/{photoId}-display.webp
 * photos/{ownerId}/{recipeId}/{photoId}-thumbnail.webp
 * </pre>
 *
 * Every key segment is a server-generated UUID. S3 writes are atomic, so there are no temporary
 * objects and no folders to clean up. The bucket is versioned: a delete leaves an earlier copy that
 * only the owner of the AWS account can restore, and which expires after 30 days. Only keys that
 * match the layout are ever listed or removed.
 */
@Component
@ConditionalOnProperty(name = "cooknote.photos.storage", havingValue = "s3")
class S3PhotoStorage implements PhotoStorage {

    private static final String PREFIX = "photos/";
    private static final Pattern KEY = Pattern.compile(
            "photos/(" + UUID_TEXT + ")/(" + UUID_TEXT + ")/(" + UUID_TEXT + ")-(display|thumbnail)\\.webp");
    private static final int MAX_DELETE_BATCH = 1000;
    private static final String CONTENT_TYPE = "image/webp";

    private final S3Client client;
    private final String bucket;

    S3PhotoStorage(S3Client client, PhotoStorageProperties properties) {
        this.client = client;
        this.bucket = properties.s3().bucket();
    }

    @Override
    public void write(UUID ownerId, UUID recipeId, UUID photoId, ProcessedPhoto photo) {
        put(key(ownerId, recipeId, photoId, Variant.DISPLAY), photo.display());
        put(key(ownerId, recipeId, photoId, Variant.THUMBNAIL), photo.thumbnail());
    }

    private void put(String key, byte[] bytes) {
        client.putObject(
                PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(CONTENT_TYPE)
                        .build(),
                RequestBody.fromBytes(bytes));
    }

    @Override
    public Optional<byte[]> read(UUID ownerId, UUID recipeId, UUID photoId, Variant variant) {
        try {
            return Optional.of(client.getObjectAsBytes(GetObjectRequest.builder()
                            .bucket(bucket)
                            .key(key(ownerId, recipeId, photoId, variant))
                            .build())
                    .asByteArray());
        } catch (NoSuchKeyException ex) {
            return Optional.empty();
        }
    }

    @Override
    public void deletePhoto(UUID ownerId, UUID recipeId, UUID photoId) {
        deleteKeys(List.of(
                key(ownerId, recipeId, photoId, Variant.DISPLAY), key(ownerId, recipeId, photoId, Variant.THUMBNAIL)));
    }

    @Override
    public void deleteRecipe(UUID ownerId, UUID recipeId) {
        deleteKeys(keysUnder(PREFIX + ownerId + "/" + recipeId + "/"));
    }

    @Override
    public void deleteOwner(UUID ownerId) {
        deleteKeys(keysUnder(PREFIX + ownerId + "/"));
    }

    @Override
    public List<StoredFile> files() {
        List<StoredFile> files = new ArrayList<>();
        forEachMatching(
                PREFIX,
                (object, matcher) -> files.add(new StoredFile(
                        UUID.fromString(matcher.group(1)),
                        UUID.fromString(matcher.group(2)),
                        UUID.fromString(matcher.group(3)),
                        Variant.fromPathValue(matcher.group(4)).orElseThrow(),
                        false,
                        object.lastModified())));
        return files;
    }

    @Override
    public void delete(StoredFile file) {
        deleteKeys(List.of(key(file.ownerId(), file.recipeId(), file.photoId(), file.variant())));
    }

    /** S3 has no folders, so there is nothing to remove. */
    @Override
    public int deleteEmptyFolders(Instant before) {
        return 0;
    }

    // --- Helpers ----------------------------------------------------------------------------------------

    private static String key(UUID ownerId, UUID recipeId, UUID photoId, Variant variant) {
        return PREFIX + ownerId + "/" + recipeId + "/" + photoId + "-" + variant.pathValue() + ".webp";
    }

    /** Keys under a prefix that match the layout. */
    private List<String> keysUnder(String prefix) {
        List<String> keys = new ArrayList<>();
        forEachMatching(prefix, (object, matcher) -> keys.add(object.key()));
        return keys;
    }

    /** Every object under a prefix whose key matches the layout, across all pages; others are skipped. */
    private void forEachMatching(String prefix, BiConsumer<S3Object, Matcher> action) {
        for (S3Object object : client.listObjectsV2Paginator(ListObjectsV2Request.builder()
                        .bucket(bucket)
                        .prefix(prefix)
                        .build())
                .contents()) {
            Matcher matcher = KEY.matcher(object.key());
            if (matcher.matches()) {
                action.accept(object, matcher);
            }
        }
    }

    private void deleteKeys(List<String> keys) {
        for (int from = 0; from < keys.size(); from += MAX_DELETE_BATCH) {
            List<ObjectIdentifier> batch = keys.subList(from, Math.min(keys.size(), from + MAX_DELETE_BATCH)).stream()
                    .map(key -> ObjectIdentifier.builder().key(key).build())
                    .toList();
            DeleteObjectsResponse response = client.deleteObjects(DeleteObjectsRequest.builder()
                    .bucket(bucket)
                    .delete(Delete.builder().objects(batch).quiet(true).build())
                    .build());
            if (response.hasErrors() && !response.errors().isEmpty()) {
                throw new IllegalStateException(
                        "S3 could not delete " + response.errors().size() + " photo object(s): "
                                + response.errors().getFirst().code());
            }
        }
    }
}
