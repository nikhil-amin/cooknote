package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.files;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.multipart;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoIdOf;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoRows;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.putPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.editBody;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** {@code PUT} and {@code DELETE /api/v1/recipes/{id}/photo} (spec US2, FR-003 to FR-005, research R9). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class RecipePhotoApiIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    /** Would be refused as PHOTO_UNSUPPORTED_TYPE if it were ever looked at. */
    private static final byte[] NOT_AN_IMAGE = "not an image".getBytes(java.nio.charset.StandardCharsets.UTF_8);

    private static String photoPath(UUID recipe) {
        return "/api/v1/recipes/" + recipe + "/photo";
    }

    private Instant updatedAt(UUID recipe) {
        return jdbc.queryForObject("SELECT updated_at FROM recipe WHERE id = ?", Timestamp.class, recipe)
                .toInstant();
    }

    private long version(UUID recipe) {
        return jdbc.queryForObject("SELECT version FROM recipe WHERE id = ?", Long.class, recipe);
    }

    @Test
    void addingAPhotoAnswersItAndTouchesTheRecipeButNotItsVersion() {
        try (User owner = newUser(port, jdbc, "AddPhoto")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            Instant before = updatedAt(recipe);

            Response response = putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();
            JsonNode member = response.json().path("photo");
            assertThat(member.path("thumbnailUrl").asString()).isEqualTo(thumbnailPath(photo));
            assertThat(member.path("displayUrl").asString()).isEqualTo(displayPath(photo));
            assertThat(member.path("width").asInt()).isEqualTo(800);
            assertThat(member.path("height").asInt()).isEqualTo(600);
            Instant answered = Instant.parse(response.json().path("updatedAt").asString());
            assertThat(answered).isEqualTo(updatedAt(recipe)).isNotEqualTo(before);
            assertThat(version(recipe)).isZero();
            assertThat(response.header("Cache-Control")).hasValue("no-store");
            servedImage(fetch(port, displayPath(photo), owner.client()));
            servedImage(fetch(port, thumbnailPath(photo), owner.client()));
        }
    }

    @Test
    void replacingAPhotoRetiresTheOldOne() {
        try (User owner = newUser(port, jdbc, "ReplacePhoto")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");
            UUID old = photoIdOf(jdbc, recipe).orElseThrow();

            Response response = putPhoto(owner.client(), recipe, TestImages.png(400, 300, false), "image/png");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            UUID replacement = photoIdOf(jdbc, recipe).orElseThrow();
            assertThat(replacement).isNotEqualTo(old);
            assertThat(photoRows(jdbc, recipe)).isEqualTo(1);
            assertThat(fetch(port, displayPath(old), owner.client()).status()).isEqualTo(404);
            assertThat(fetch(port, thumbnailPath(old), owner.client()).status()).isEqualTo(404);
            servedImage(fetch(port, displayPath(replacement), owner.client()));
            assertThat(files(storage, owner.id()))
                    .containsExactly(
                            recipe + "/" + replacement + "-display.webp",
                            recipe + "/" + replacement + "-thumbnail.webp");
            assertThat(version(recipe)).isZero();
        }
    }

    @Test
    void removingAPhotoDeletesItAndItsFiles() {
        try (User owner = newUser(port, jdbc, "RemovePhoto")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();

            Response response = owner.client().delete(photoPath(recipe));

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertThat(photoRows(jdbc, recipe)).isZero();
            assertThat(owner.client()
                            .get("/api/v1/recipes/" + recipe)
                            .json()
                            .path("photo")
                            .isNull())
                    .isTrue();
            assertThat(fetch(port, displayPath(photo), owner.client()).status()).isEqualTo(404);
            assertThat(files(storage, owner.id())).isEmpty();
            assertThat(version(recipe)).isZero();
        }
    }

    @Test
    void removingWhenThereIsNoPhotoChangesNothing() {
        try (User owner = newUser(port, jdbc, "RemoveNone")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            Instant before = updatedAt(recipe);

            Response response = owner.client().delete(photoPath(recipe));

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertThat(updatedAt(recipe)).isEqualTo(before);
        }
    }

    @Test
    void aMissingPhotoPartIsAFieldError() {
        try (User owner = newUser(port, jdbc, "MissingPart")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");

            Response response = multipart(owner.client(), "PUT", photoPath(recipe), Part.json("something-else", "{}"));

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            JsonNode error = response.json().path("errors").path(0);
            assertThat(error.path("field").asString()).isEqualTo("photo");
            assertThat(error.path("code").asString()).isEqualTo("REQUIRED");
        }
    }

    static Stream<Arguments> rejections() {
        byte[] oversize = new byte[(int) PhotoValidator.MAX_BYTES + 1];
        byte[] jpeg = TestImages.jpeg(64, 48);
        System.arraycopy(jpeg, 0, oversize, 0, jpeg.length);
        return Stream.of(
                Arguments.of("oversize", oversize, "image/jpeg", 413, "PHOTO_TOO_LARGE"),
                Arguments.of("renamed PDF", TestImages.pdf(), "image/jpeg", 415, "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of("mismatched type", TestImages.webp(64, 48), "image/png", 415, "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of(
                        "animated", TestImages.resource("animated.webp"), "image/webp", 415, "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of("truncated", TestImages.truncatedJpeg(), "image/jpeg", 400, "PHOTO_INVALID_IMAGE"),
                Arguments.of(
                        "dimensions",
                        TestImages.webpClaiming(7_000, 7_000),
                        "image/webp",
                        400,
                        "PHOTO_DIMENSIONS_TOO_LARGE"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejections")
    void aRejectedPhotoLeavesTheExistingOneAlone(String name, byte[] bytes, String type, int status, String code) {
        try (User owner = newUser(port, jdbc, "RejectPhoto")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();
            Instant before = updatedAt(recipe);

            Response response = putPhoto(owner.client(), recipe, bytes, type);

            assertThat(response.status()).as(response.body()).isEqualTo(status);
            assertThat(response.code()).isEqualTo(code);
            assertThat(photoIdOf(jdbc, recipe)).hasValue(photo);
            assertThat(updatedAt(recipe)).isEqualTo(before);
            assertThat(files(storage, owner.id())).hasSize(2);
            servedImage(fetch(port, displayPath(photo), owner.client()));
        }
    }

    @Test
    void otherUsersUnknownAndMalformedRecipesAreNotFound() {
        try (User owner = newUser(port, jdbc, "PhotoOwner");
                User other = newUser(port, jdbc, "PhotoIntruder")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            byte[] jpeg = TestImages.jpeg(64, 48);

            for (String id : new String[] {recipe.toString(), UUID.randomUUID().toString(), "not-a-uuid"}) {
                Response put = putPhoto(other.client(), id, jpeg, "image/jpeg");
                assertThat(put.status()).as(put.body()).isEqualTo(404);
                assertThat(put.code()).isEqualTo("RECIPE_NOT_FOUND");
                // Ownership is checked before the upload is looked at: no photo error for a non-image.
                Response notAnImage = putPhoto(other.client(), id, NOT_AN_IMAGE, "image/jpeg");
                assertThat(notAnImage.status()).as(notAnImage.body()).isEqualTo(404);
                assertThat(notAnImage.code()).isEqualTo("RECIPE_NOT_FOUND");
                Response missingPart = multipart(
                        other.client(), "PUT", "/api/v1/recipes/" + id + "/photo", Part.json("something-else", "{}"));
                assertThat(missingPart.status()).as(missingPart.body()).isEqualTo(404);
                assertThat(missingPart.code()).isEqualTo("RECIPE_NOT_FOUND");
                Response delete = other.client().delete("/api/v1/recipes/" + id + "/photo");
                assertThat(delete.status()).as(delete.body()).isEqualTo(404);
                assertThat(delete.code()).isEqualTo("RECIPE_NOT_FOUND");
            }
            assertThat(photoRows(jdbc, recipe)).isZero();
            assertThat(files(storage, other.id())).isEmpty();
            assertThat(files(storage, owner.id())).isEmpty();
        }
    }

    @Test
    void changesNeedASessionAndTheCsrfToken() {
        try (User owner = newUser(port, jdbc, "PhotoGuard");
                ApiClient visitor = anonymous(port)) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            byte[] jpeg = TestImages.jpeg(64, 48);

            Response anonymousPut = putPhoto(visitor, recipe, jpeg, "image/jpeg");
            assertThat(anonymousPut.status()).as(anonymousPut.body()).isEqualTo(401);
            Response noCsrf =
                    multipart(owner.client(), "PUT", photoPath(recipe), false, Part.photo(jpeg, "image/jpeg"));
            assertThat(noCsrf.status()).as(noCsrf.body()).isEqualTo(403);
            Response noCsrfDelete = owner.client().sendWithoutCsrf("DELETE", photoPath(recipe), null);
            assertThat(noCsrfDelete.status()).as(noCsrfDelete.body()).isEqualTo(403);
            assertThat(photoRows(jdbc, recipe)).isZero();
        }
    }

    @Test
    void anEditLoadedBeforeAPhotoChangeStillSaves() {
        try (User owner = newUser(port, jdbc, "PhotoEdit")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            long loaded = owner.client()
                    .get("/api/v1/recipes/" + recipe)
                    .json()
                    .path("version")
                    .asLong();

            putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");
            owner.client().delete(photoPath(recipe));
            putPhoto(owner.client(), recipe, TestImages.jpeg(800, 600), "image/jpeg");
            Response edited = owner.client().put("/api/v1/recipes/" + recipe, editBody("Edited dal", loaded));

            assertThat(edited.status()).as(edited.body()).isEqualTo(200);
            assertThat(edited.json().path("version").asLong()).isEqualTo(loaded + 1);
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();
            assertThat(edited.json().path("photo").path("displayUrl").asString())
                    .isEqualTo(displayPath(photo));
        }
    }
}
