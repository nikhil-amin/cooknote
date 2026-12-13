package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.files;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.ownerFolder;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoRows;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.PASSWORD;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * Photos go with their recipe or account: the rows in the deletion's transaction, the files after it
 * commits; a failed file removal never undoes the deletion and the sweep cleans up (spec US5,
 * FR-016 to FR-018, research R11, R12).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@ExtendWith(OutputCaptureExtension.class)
class PhotoLifecycleIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties properties;

    @MockitoSpyBean
    private PhotoStorage storage;

    @Autowired
    private PhotoSweeper sweeper;

    private static Response deleteAccount(User user) {
        return user.client().post("/api/v1/account/deletion", Map.of("password", PASSWORD));
    }

    @Test
    void deletingARecipeRemovesItsPhotoAndOnlyItsFiles() {
        try (User owner = newUser(port, jdbc, "RecipeGone")) {
            UUID doomed = insertPublicRecipe(jdbc, owner.id(), "Doomed", "VEG", Instant.now());
            UUID kept = insertRecipe(jdbc, owner.id(), "Kept");
            UUID doomedPhoto = insertPhoto(jdbc, properties, owner.id(), doomed);
            UUID keptPhoto = insertPhoto(jdbc, properties, owner.id(), kept);

            Response response = owner.client().delete("/api/v1/recipes/" + doomed);

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertThat(photoRows(jdbc, doomed)).isZero();
            assertThat(fetch(port, displayPath(doomedPhoto), null).status()).isEqualTo(404);
            assertThat(fetch(port, thumbnailPath(doomedPhoto), owner.client()).status())
                    .isEqualTo(404);
            assertThat(Files.exists(ownerFolder(properties, owner.id()).resolve(doomed.toString())))
                    .isFalse();
            assertThat(files(properties, owner.id()))
                    .containsExactly(
                            kept + "/" + keptPhoto + "-display.webp", kept + "/" + keptPhoto + "-thumbnail.webp");
            assertThat(fetch(port, displayPath(keptPhoto), owner.client()).status())
                    .isEqualTo(200);
        }
    }

    @Test
    void deletingAnAccountRemovesAllItsPhotosAndOnlyThose() {
        try (User leaver = newUser(port, jdbc, "AccountGone");
                User stayer = newUser(port, jdbc, "AccountKept")) {
            List<UUID> photos = List.of(
                    insertPhoto(jdbc, properties, leaver.id(), insertRecipe(jdbc, leaver.id(), "One")),
                    insertPhoto(
                            jdbc,
                            properties,
                            leaver.id(),
                            insertPublicRecipe(jdbc, leaver.id(), "Two", "VEG", Instant.now())));
            UUID otherRecipe = insertRecipe(jdbc, stayer.id(), "Theirs");
            UUID otherPhoto = insertPhoto(jdbc, properties, stayer.id(), otherRecipe);

            Response response = deleteAccount(leaver);

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            for (UUID photo : photos) {
                assertThat(fetch(port, displayPath(photo), null).status()).isEqualTo(404);
                assertThat(fetch(port, thumbnailPath(photo), null).status()).isEqualTo(404);
            }
            assertThat(Files.exists(ownerFolder(properties, leaver.id()))).isFalse();
            assertThat(files(properties, stayer.id())).hasSize(2);
            assertThat(fetch(port, displayPath(otherPhoto), stayer.client()).status())
                    .isEqualTo(200);
        }
    }

    @Test
    void aFailedFileRemovalKeepsTheDeletionAndTheSweepCleansUp(CapturedOutput output) {
        doThrow(new IllegalStateException("simulated disk failure"))
                .when(storage)
                .deleteRecipe(any(), any());
        doThrow(new IllegalStateException("simulated disk failure"))
                .when(storage)
                .deleteOwner(any());

        try (User owner = newUser(port, jdbc, "DiskTrouble")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Doomed");
            UUID photo = insertPhoto(jdbc, properties, owner.id(), recipe);
            UUID second = insertRecipe(jdbc, owner.id(), "Also doomed");
            insertPhoto(jdbc, properties, owner.id(), second);

            assertThat(owner.client().delete("/api/v1/recipes/" + recipe).status())
                    .isEqualTo(204);
            assertThat(photoRows(jdbc, recipe)).isZero();
            assertThat(fetch(port, displayPath(photo), owner.client()).status()).isEqualTo(404);
            assertThat(deleteAccount(owner).status()).isEqualTo(204);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM user_account WHERE id = ?", Integer.class, owner.id()))
                    .isZero();

            assertThat(output.getOut())
                    .contains("event=PHOTO_FILES_DELETE_FAILED scope=recipe")
                    .contains("event=PHOTO_FILES_DELETE_FAILED scope=account");
            assertThat(files(properties, owner.id())).hasSize(4);

            sweeper.sweep(Instant.now().plus(Duration.ofHours(2)));

            assertThat(files(properties, owner.id())).isEmpty();
            assertThat(Files.exists(ownerFolder(properties, owner.id()))).isFalse();
        }
    }
}
