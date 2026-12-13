package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The hourly sweep (research R12, data-model.md invariant 5), run with an explicit time: only
 * layout files without a matching photo, and empty layout folders, older than the grace period go.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@ExtendWith(OutputCaptureExtension.class)
class PhotoSweeperIT {

    private static final Pattern SWEEP_LINE =
            Pattern.compile("event=PHOTO_SWEEP filesRemoved=\\d+ foldersRemoved=\\d+ filesKept=\\d+");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    @Autowired
    private PhotoSweeper sweeper;

    private Path file(Path folder, String name, Instant modified) throws IOException {
        Files.createDirectories(folder);
        Path file = folder.resolve(name);
        Files.write(file, TestImages.webp(8, 8));
        Files.setLastModifiedTime(file, FileTime.from(modified));
        return file;
    }

    private static void age(Path path, Instant modified) throws IOException {
        Files.setLastModifiedTime(path, FileTime.from(modified));
    }

    private static long sweepLines(CapturedOutput output) {
        return SWEEP_LINE.matcher(output.getOut()).results().count();
    }

    @Test
    void removesOnlyOldFilesAndFoldersThatNoPhotoOwns(CapturedOutput output) throws IOException {
        Instant now = Instant.now();
        Instant old = now.minus(Duration.ofHours(2));
        Instant young = now.minus(Duration.ofMinutes(10));
        Path root = storage.root();

        try (User owner = newUser(port, jdbc, "Swept")) {
            // A stored photo, its files old: kept.
            UUID recipe = insertRecipe(jdbc, owner.id(), "Kept");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);
            Path recipeFolder = root.resolve(owner.id().toString()).resolve(recipe.toString());
            Path keptDisplay = recipeFolder.resolve(photo + "-display.webp");
            Path keptThumbnail = recipeFolder.resolve(photo + "-thumbnail.webp");
            age(keptDisplay, old);
            age(keptThumbnail, old);

            // The photo of an unfinished entry, its files old: kept (010 research R5).
            UUID entry = SubmissionTestSupport.submit(owner.client(), "Chop.");
            String planned = jdbc.queryForObject(
                    "SELECT planned_recipe_id::text FROM submission WHERE id = ?", String.class, entry);
            UUID entryPhoto = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO submission_photo (submission_id, id, width, height, created_at)"
                            + " VALUES (?, ?, 8, 8, now())",
                    entry,
                    entryPhoto);
            Path entryFolder = root.resolve(owner.id().toString()).resolve(planned);
            Path entryDisplay = file(entryFolder, entryPhoto + "-display.webp", old);
            Path entryOrphan = file(entryFolder, UUID.randomUUID() + "-display.webp", old);

            // Orphans in the same folder.
            UUID orphan = UUID.randomUUID();
            Path oldOrphan = file(recipeFolder, orphan + "-display.webp", old);
            Path youngOrphan = file(recipeFolder, orphan + "-thumbnail.webp", young);
            Path oldTemporary = file(recipeFolder, photo + "-display.webp.tmp", old);
            Path youngTemporary = file(recipeFolder, photo + "-thumbnail.webp.tmp", young);
            Path outsideLayout = file(recipeFolder, "notes.txt", old);
            Path upperCase = file(recipeFolder, UUID.randomUUID().toString().toUpperCase() + "-display.webp", old);

            // The stored photo's ID under another recipe and under another owner: not its files.
            Path otherRecipeFolder = root.resolve(owner.id().toString())
                    .resolve(UUID.randomUUID().toString());
            Path wrongRecipe = file(otherRecipeFolder, photo + "-display.webp", old);
            UUID stranger = UUID.randomUUID();
            Path strangerFolder = root.resolve(stranger.toString());
            Path wrongOwner = file(strangerFolder.resolve(recipe.toString()), photo + "-thumbnail.webp", old);

            // Empty folders, old and young, and a folder outside the layout.
            Path emptyOld = Files.createDirectories(root.resolve(owner.id().toString())
                    .resolve(UUID.randomUUID().toString()));
            Path emptyYoung = Files.createDirectories(root.resolve(owner.id().toString())
                    .resolve(UUID.randomUUID().toString()));
            Path foreignFolder = root.resolve("not-a-photo-folder-" + UUID.randomUUID());
            Path foreignFile = file(foreignFolder, orphan + "-display.webp", old);
            age(foreignFolder, old);
            age(emptyOld, old);
            age(emptyYoung, young);
            age(otherRecipeFolder, old);
            age(strangerFolder.resolve(recipe.toString()), old);
            age(strangerFolder, old);
            age(recipeFolder, old);
            long linesBefore = sweepLines(output);

            sweeper.sweep(now);

            assertThat(keptDisplay).exists();
            assertThat(keptThumbnail).exists();
            assertThat(entryDisplay).exists();
            assertThat(entryOrphan).doesNotExist();
            assertThat(oldOrphan).doesNotExist();
            assertThat(youngOrphan).exists();
            assertThat(oldTemporary).doesNotExist();
            assertThat(youngTemporary).exists();
            assertThat(outsideLayout).exists();
            assertThat(upperCase).exists();
            assertThat(wrongRecipe).doesNotExist();
            assertThat(wrongOwner).doesNotExist();
            assertThat(emptyOld).doesNotExist();
            assertThat(emptyYoung).exists();
            assertThat(foreignFile).exists();
            assertThat(recipeFolder).exists();
            assertThat(sweepLines(output)).isEqualTo(linesBefore + 1);

            // Clean up what this test left outside any account's folder.
            Files.delete(foreignFile);
            Files.delete(foreignFolder);
            Files.deleteIfExists(otherRecipeFolder);
            if (Files.isDirectory(strangerFolder.resolve(recipe.toString()))) {
                Files.delete(strangerFolder.resolve(recipe.toString()));
            }
            Files.deleteIfExists(strangerFolder);
        }
    }
}
