package com.nikhilamin.cooknote.photo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.photo.PhotoStorage.StoredFile;
import com.nikhilamin.cooknote.photo.PhotoStorage.Variant;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The storage layout, atomic writes, layout-only removal and the startup check (research R6). */
class LocalPhotoStorageTest {

    @TempDir
    private Path temp;

    private Path root;
    private LocalPhotoStorage storage;
    private final UUID owner = UUID.randomUUID();
    private final UUID recipe = UUID.randomUUID();
    private final UUID photo = UUID.randomUUID();
    private final ProcessedPhoto bytes = new ProcessedPhoto(new byte[] {1, 2, 3}, new byte[] {4, 5}, 10, 10);

    @BeforeEach
    void setUp() {
        root = temp.resolve("photos");
        storage = new LocalPhotoStorage(new PhotoStorageProperties(root.toString(), true));
    }

    private Path recipeFolder() {
        return root.resolve(owner.toString()).resolve(recipe.toString());
    }

    private List<String> names(Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void writesBothVersionsAtTheLayoutPathsWithNoTemporaryFilesLeft() throws IOException {
        storage.write(owner, recipe, photo, bytes);

        assertThat(names(recipeFolder())).containsExactly(photo + "-display.webp", photo + "-thumbnail.webp");
        assertThat(Files.readAllBytes(recipeFolder().resolve(photo + "-display.webp")))
                .containsExactly(1, 2, 3);
    }

    @Test
    void readsEachVersionAndNothingForAMissingFile() {
        storage.write(owner, recipe, photo, bytes);

        assertThat(storage.read(owner, recipe, photo, Variant.DISPLAY))
                .hasValueSatisfying(b -> assertThat(b).containsExactly(1, 2, 3));
        assertThat(storage.read(owner, recipe, photo, Variant.THUMBNAIL))
                .hasValueSatisfying(b -> assertThat(b).containsExactly(4, 5));
        assertThat(storage.read(owner, recipe, UUID.randomUUID(), Variant.DISPLAY))
                .isEmpty();
        assertThat(storage.read(UUID.randomUUID(), recipe, photo, Variant.DISPLAY))
                .isEmpty();
    }

    @Test
    void deletingAPhotoRemovesItsFilesAndTemporaryFilesOnly() throws IOException {
        UUID other = UUID.randomUUID();
        storage.write(owner, recipe, photo, bytes);
        storage.write(owner, recipe, other, bytes);
        Files.writeString(recipeFolder().resolve(photo + "-display.webp.tmp"), "half");

        storage.deletePhoto(owner, recipe, photo);

        assertThat(names(recipeFolder())).containsExactly(other + "-display.webp", other + "-thumbnail.webp");
    }

    @Test
    void deletingARecipeRemovesOnlyLayoutNamesAndKeepsAFolderWithStrayFiles() throws IOException {
        storage.write(owner, recipe, photo, bytes);
        Files.writeString(recipeFolder().resolve("notes.txt"), "keep me");

        storage.deleteRecipe(owner, recipe);

        assertThat(names(recipeFolder())).containsExactly("notes.txt");
    }

    @Test
    void deletingARecipeWithOnlyPhotoFilesRemovesItsFolder() {
        UUID otherRecipe = UUID.randomUUID();
        storage.write(owner, recipe, photo, bytes);
        storage.write(owner, otherRecipe, UUID.randomUUID(), bytes);

        storage.deleteRecipe(owner, recipe);

        assertThat(recipeFolder()).doesNotExist();
        assertThat(root.resolve(owner.toString()).resolve(otherRecipe.toString()))
                .isDirectory();
    }

    @Test
    void deletingAnOwnerRemovesEveryRecipeFolderButNotStrayFiles() throws IOException {
        UUID otherOwner = UUID.randomUUID();
        storage.write(owner, recipe, photo, bytes);
        storage.write(owner, UUID.randomUUID(), UUID.randomUUID(), bytes);
        storage.write(otherOwner, UUID.randomUUID(), UUID.randomUUID(), bytes);

        storage.deleteOwner(owner);

        assertThat(root.resolve(owner.toString())).doesNotExist();
        assertThat(root.resolve(otherOwner.toString())).isDirectory();

        storage.write(owner, recipe, photo, bytes);
        Files.writeString(root.resolve(owner.toString()).resolve("notes.txt"), "keep me");
        storage.deleteOwner(owner);
        assertThat(names(root.resolve(owner.toString()))).containsExactly("notes.txt");
    }

    @Test
    void deletingWhatIsNotThereIsFine() {
        storage.deletePhoto(owner, recipe, photo);
        storage.deleteRecipe(owner, recipe);
        storage.deleteOwner(owner);
    }

    @Test
    void listsOnlyFilesThatMatchTheLayout() throws IOException {
        storage.write(owner, recipe, photo, bytes);
        UUID half = UUID.randomUUID();
        Files.writeString(recipeFolder().resolve(half + "-thumbnail.webp.tmp"), "half");
        Files.writeString(recipeFolder().resolve("notes.txt"), "x");
        Files.writeString(recipeFolder().resolve(photo + "-original.jpg"), "x");
        Files.createDirectories(root.resolve("not-a-uuid").resolve(recipe.toString()));
        Files.writeString(root.resolve("not-a-uuid").resolve(recipe.toString()).resolve(photo + "-display.webp"), "x");

        List<StoredFile> files = storage.files();

        assertThat(files)
                .extracting(StoredFile::photoId, StoredFile::variant, StoredFile::temporary)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(photo, Variant.DISPLAY, false),
                        org.assertj.core.groups.Tuple.tuple(photo, Variant.THUMBNAIL, false),
                        org.assertj.core.groups.Tuple.tuple(half, Variant.THUMBNAIL, true));
        assertThat(files).allSatisfy(file -> {
            assertThat(file.ownerId()).isEqualTo(owner);
            assertThat(file.recipeId()).isEqualTo(recipe);
        });

        storage.delete(files.stream().filter(StoredFile::temporary).findFirst().orElseThrow());
        assertThat(names(recipeFolder()))
                .containsExactly(
                        photo + "-display.webp", photo + "-original.jpg", photo + "-thumbnail.webp", "notes.txt");
    }

    @Test
    void removesOnlyEmptyFoldersOlderThanTheCutoff() throws IOException {
        Path emptyRecipe = root.resolve(owner.toString()).resolve(recipe.toString());
        Files.createDirectories(emptyRecipe);
        Path young = root.resolve(owner.toString()).resolve(UUID.randomUUID().toString());
        Files.createDirectories(young);
        Instant old = Instant.now().minus(Duration.ofHours(3));
        Files.setLastModifiedTime(emptyRecipe, FileTime.from(old));

        int removed = storage.deleteEmptyFolders(Instant.now().minus(Duration.ofHours(1)));

        assertThat(removed).isEqualTo(1);
        assertThat(emptyRecipe).doesNotExist();
        assertThat(young).isDirectory();
    }

    @Test
    void createsAMissingFolderAtStartup() {
        Path missing = temp.resolve("a").resolve("b").resolve("photos");

        LocalPhotoStorage created = new LocalPhotoStorage(new PhotoStorageProperties(missing.toString(), true));

        assertThat(missing).isDirectory();
        assertThat(created.root()).isEqualTo(missing.toAbsolutePath().normalize());
    }

    @Test
    void anUnusableFolderStopsStartupNamingTheSettingAndThePath() throws IOException {
        Path file = Files.writeString(temp.resolve("occupied"), "a file, not a folder");
        Path unusable = file.resolve("photos");

        assertThatThrownBy(() -> new LocalPhotoStorage(new PhotoStorageProperties(unusable.toString(), true)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("COOKNOTE_PHOTO_STORAGE_DIR")
                .hasMessageContaining(unusable.toAbsolutePath().normalize().toString());
    }

    @Test
    void aBlankSettingIsRefused() {
        assertThatThrownBy(() -> new PhotoStorageProperties("", true))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("COOKNOTE_PHOTO_STORAGE_DIR");
    }
}
