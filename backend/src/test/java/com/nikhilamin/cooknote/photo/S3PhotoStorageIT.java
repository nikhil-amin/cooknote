package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.S3MockSupport.keys;
import static com.nikhilamin.cooknote.photo.S3MockSupport.put;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.photo.PhotoStorage.StoredFile;
import com.nikhilamin.cooknote.photo.PhotoStorage.Variant;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;

/** The S3 photo store against a local S3 look-alike: the key layout, deletes, paging and the sweep's view. */
class S3PhotoStorageIT {

    private static S3Client client;
    private static String bucket;
    private static S3PhotoStorage storage;

    @BeforeAll
    static void start() {
        client = S3MockSupport.client();
        bucket = S3MockSupport.newBucket(client);
        storage = new S3PhotoStorage(
                client,
                new PhotoStorageProperties(
                        "s3", null, new PhotoStorageProperties.S3(bucket, S3MockSupport.REGION, null), true));
    }

    @AfterAll
    static void stop() {
        client.close();
    }

    private static ProcessedPhoto photo(int size) {
        return new ProcessedPhoto(TestImages.webp(size, size), TestImages.webp(size / 2, size / 2), size, size);
    }

    private static String key(UUID owner, UUID recipe, UUID photo, String variant) {
        return "photos/" + owner + "/" + recipe + "/" + photo + "-" + variant + ".webp";
    }

    @Test
    void writesBothVersionsUnderThePhotosPrefixAndReadsThemBack() {
        UUID owner = UUID.randomUUID();
        UUID recipe = UUID.randomUUID();
        UUID photoId = UUID.randomUUID();
        ProcessedPhoto photo = photo(64);

        storage.write(owner, recipe, photoId, photo);

        assertThat(keys(client, bucket, "photos/" + owner))
                .containsExactly(key(owner, recipe, photoId, "display"), key(owner, recipe, photoId, "thumbnail"));
        assertThat(storage.read(owner, recipe, photoId, Variant.DISPLAY)).hasValue(photo.display());
        assertThat(storage.read(owner, recipe, photoId, Variant.THUMBNAIL)).hasValue(photo.thumbnail());
    }

    @Test
    void storedObjectsAreWebpImages() {
        UUID owner = UUID.randomUUID();
        UUID recipe = UUID.randomUUID();
        UUID photoId = UUID.randomUUID();

        storage.write(owner, recipe, photoId, photo(32));

        String type = client.headObject(b -> b.bucket(bucket).key(key(owner, recipe, photoId, "display")))
                .contentType();
        assertThat(type).isEqualTo("image/webp");
    }

    @Test
    void aMissingKeyReadsAsEmpty() {
        assertThat(storage.read(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Variant.DISPLAY))
                .isEmpty();
    }

    @Test
    void deletePhotoRemovesOnlyThatPhotosTwoKeys() {
        UUID owner = UUID.randomUUID();
        UUID recipe = UUID.randomUUID();
        UUID doomed = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        storage.write(owner, recipe, doomed, photo(16));
        storage.write(owner, recipe, kept, photo(16));

        storage.deletePhoto(owner, recipe, doomed);

        assertThat(keys(client, bucket, "photos/" + owner))
                .containsExactly(key(owner, recipe, kept, "display"), key(owner, recipe, kept, "thumbnail"));
    }

    @Test
    void deleteRecipeRemovesExactlyThatRecipesKeys() {
        UUID owner = UUID.randomUUID();
        UUID doomed = UUID.randomUUID();
        UUID kept = UUID.randomUUID();
        storage.write(owner, doomed, UUID.randomUUID(), photo(16));
        storage.write(owner, doomed, UUID.randomUUID(), photo(16));
        UUID keptPhoto = UUID.randomUUID();
        storage.write(owner, kept, keptPhoto, photo(16));

        storage.deleteRecipe(owner, doomed);

        assertThat(keys(client, bucket, "photos/" + owner + "/" + doomed)).isEmpty();
        assertThat(keys(client, bucket, "photos/" + owner))
                .containsExactly(key(owner, kept, keptPhoto, "display"), key(owner, kept, keptPhoto, "thumbnail"));
    }

    @Test
    void deleteOwnerRemovesEveryKeyOfThatOwnerAndNobodyElses() {
        UUID leaver = UUID.randomUUID();
        UUID stayer = UUID.randomUUID();
        storage.write(leaver, UUID.randomUUID(), UUID.randomUUID(), photo(16));
        storage.write(leaver, UUID.randomUUID(), UUID.randomUUID(), photo(16));
        storage.write(stayer, UUID.randomUUID(), UUID.randomUUID(), photo(16));

        storage.deleteOwner(leaver);

        assertThat(keys(client, bucket, "photos/" + leaver)).isEmpty();
        assertThat(keys(client, bucket, "photos/" + stayer)).hasSize(2);
    }

    @Test
    void deleteOwnerLeavesKeysOutsideTheLayoutAlone() {
        UUID owner = UUID.randomUUID();
        String stray = "photos/" + owner + "/notes.txt";
        put(client, bucket, stray, new byte[] {1});
        storage.write(owner, UUID.randomUUID(), UUID.randomUUID(), photo(16));

        storage.deleteOwner(owner);

        assertThat(keys(client, bucket, "photos/" + owner)).containsExactly(stray);
    }

    @Test
    void filesPagesPastAThousandObjectsAndIgnoresKeysOutsideTheLayout() {
        // A prefix of its own would hide paging, so this puts the objects straight under photos/.
        UUID owner = UUID.randomUUID();
        UUID recipe = UUID.randomUUID();
        List<UUID> photoIds = new ArrayList<>();
        byte[] bytes = new byte[] {1};
        for (int i = 0; i < 1005; i++) {
            UUID photoId = UUID.randomUUID();
            photoIds.add(photoId);
            put(client, bucket, key(owner, recipe, photoId, "display"), bytes);
        }
        put(client, bucket, "photos/not-a-uuid.txt", bytes);
        put(client, bucket, "photos/" + owner + "/" + recipe + "/readme.txt", bytes);
        put(client, bucket, "backups/cooknote-2026-12-15T0000Z.sql.gz", bytes);

        List<StoredFile> files = storage.files().stream()
                .filter(file -> file.ownerId().equals(owner))
                .toList();

        assertThat(files).hasSize(1005);
        assertThat(files).allSatisfy(file -> {
            assertThat(file.temporary()).isFalse();
            assertThat(file.variant()).isEqualTo(Variant.DISPLAY);
            assertThat(file.recipeId()).isEqualTo(recipe);
            assertThat(file.modified()).isBefore(Instant.now().plusSeconds(60));
        });
        assertThat(files.stream().map(StoredFile::photoId)).containsExactlyInAnyOrderElementsOf(photoIds);
        assertThat(storage.files()).noneMatch(file -> file.photoId() == null);
    }

    @Test
    void deleteRemovesOneKeyFoundByFiles() {
        UUID owner = UUID.randomUUID();
        UUID recipe = UUID.randomUUID();
        UUID photoId = UUID.randomUUID();
        storage.write(owner, recipe, photoId, photo(16));
        StoredFile thumbnail = storage.files().stream()
                .filter(file -> file.photoId().equals(photoId) && file.variant() == Variant.THUMBNAIL)
                .findFirst()
                .orElseThrow();

        storage.delete(thumbnail);

        assertThat(keys(client, bucket, "photos/" + owner)).containsExactly(key(owner, recipe, photoId, "display"));
    }

    @Test
    void thereAreNoFoldersToClean() {
        assertThat(storage.deleteEmptyFolders(Instant.now().plusSeconds(3600))).isZero();
    }
}
