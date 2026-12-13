package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.files;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.multipart;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoIdOf;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoRows;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.ownerOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.saveBody;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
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

/** Saving a reviewed draft with a photo (spec US1, FR-001, FR-002, FR-006 to FR-010, research R8). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class DraftPhotoSaveIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private PhotoStorageProperties storage;

    @Autowired
    private PhotoSweeper sweeper;

    private UUID readySubmission(ApiClient client) {
        UUID id = submit(client, RECIPE);
        worker.runOnce();
        assertThat(status(jdbc, id)).isEqualTo("ANALYSIS_READY");
        return id;
    }

    private static Response saveWithPhoto(ApiClient client, UUID submission, String body, Part... photo) {
        Part[] parts = Stream.concat(Stream.of(Part.json("recipe", body)), Arrays.stream(photo))
                .toArray(Part[]::new);
        return multipart(client, "POST", "/api/v1/submissions/" + submission + "/recipe", parts);
    }

    static Stream<Arguments> formats() {
        return Stream.of(
                Arguments.of("image/jpeg", TestImages.jpeg(640, 480)),
                Arguments.of("image/png", TestImages.png(640, 480, true)),
                Arguments.of("image/webp", TestImages.webp(640, 480)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formats")
    void aDraftSavedWithAPhotoHasIt(String type, byte[] bytes) {
        try (ApiClient client = newUser(port, "DraftPhoto")) {
            UUID submission = readySubmission(client);
            UUID owner = ownerOf(jdbc, submission);

            Response response = saveWithPhoto(client, submission, saveBody("Paneer curry"), Part.photo(bytes, type));

            assertThat(response.status()).as(response.body()).isEqualTo(201);
            UUID recipe = UUID.fromString(response.json().path("recipeId").asString());
            assertThat(status(jdbc, submission)).isEqualTo("SAVED");
            assertThat(photoRows(jdbc, recipe)).isEqualTo(1);
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();

            JsonNode member = client.get("/api/v1/recipes/" + recipe).json().path("photo");
            assertThat(member.path("thumbnailUrl").asString()).isEqualTo(thumbnailPath(photo));
            assertThat(member.path("displayUrl").asString()).isEqualTo(displayPath(photo));
            assertThat(member.path("width").asInt()).isEqualTo(640);
            assertThat(member.path("height").asInt()).isEqualTo(480);

            servedImage(fetch(port, displayPath(photo), client));
            servedImage(fetch(port, thumbnailPath(photo), client));
            assertThat(files(storage, owner))
                    .containsExactly(recipe + "/" + photo + "-display.webp", recipe + "/" + photo + "-thumbnail.webp");
        }
    }

    @Test
    void multipartWithoutAPhotoAndTheJsonBodyBothSaveWithoutAPhoto() {
        try (ApiClient client = newUser(port, "DraftNoPhoto")) {
            UUID first = readySubmission(client);
            UUID second = readySubmission(client);

            Response multipartSave = saveWithPhoto(client, first, saveBody("No photo"));
            Response jsonSave = client.post("/api/v1/submissions/" + second + "/recipe", saveBody("No photo"));

            for (Response response : new Response[] {multipartSave, jsonSave}) {
                assertThat(response.status()).as(response.body()).isEqualTo(201);
                String recipe = response.json().path("recipeId").asString();
                assertThat(photoRows(jdbc, UUID.fromString(recipe))).isZero();
                assertThat(client.get("/api/v1/recipes/" + recipe)
                                .json()
                                .path("photo")
                                .isNull())
                        .isTrue();
            }
            assertThat(files(storage, ownerOf(jdbc, first))).isEmpty();
        }
    }

    @Test
    void aMultipartSaveWithoutTheRecipePartIsAFieldError() {
        try (ApiClient client = newUser(port, "DraftNoRecipe")) {
            UUID submission = readySubmission(client);

            Response response = multipart(
                    client,
                    "POST",
                    "/api/v1/submissions/" + submission + "/recipe",
                    Part.photo(TestImages.jpeg(64, 48), "image/jpeg"));

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            JsonNode error = response.json().path("errors").path(0);
            assertThat(error.path("field").asString()).isEqualTo("recipe");
            assertThat(error.path("code").asString()).isEqualTo("REQUIRED");
            assertThat(recipeCount(jdbc, submission)).isZero();
        }
    }

    static Stream<Arguments> rejections() {
        byte[] oversize = new byte[(int) PhotoValidator.MAX_BYTES + 1];
        byte[] jpeg = TestImages.jpeg(64, 48);
        System.arraycopy(jpeg, 0, oversize, 0, jpeg.length);
        return Stream.of(
                Arguments.of("oversize", Part.photo(oversize, "image/jpeg"), 413, "PHOTO_TOO_LARGE"),
                Arguments.of(
                        "renamed PDF",
                        Part.photo(TestImages.pdf(), "image/jpeg", "dish.jpg"),
                        415,
                        "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of(
                        "mismatched type",
                        Part.photo(TestImages.png(64, 48, false), "image/jpeg"),
                        415,
                        "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of(
                        "animated",
                        Part.photo(TestImages.resource("animated.png"), "image/png"),
                        415,
                        "PHOTO_UNSUPPORTED_TYPE"),
                Arguments.of(
                        "truncated", Part.photo(TestImages.truncatedJpeg(), "image/jpeg"), 400, "PHOTO_INVALID_IMAGE"),
                Arguments.of(
                        "dimensions",
                        Part.photo(TestImages.pngClaiming(12_001, 100), "image/png"),
                        400,
                        "PHOTO_DIMENSIONS_TOO_LARGE"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rejections")
    void aRejectedPhotoSavesNothing(String name, Part photo, int httpStatus, String code) {
        try (ApiClient client = newUser(port, "DraftRejected")) {
            UUID submission = readySubmission(client);
            UUID owner = ownerOf(jdbc, submission);

            Response response = saveWithPhoto(client, submission, saveBody("Paneer curry"), photo);

            assertThat(response.status()).as(response.body()).isEqualTo(httpStatus);
            assertThat(response.code()).isEqualTo(code);
            assertThat(recipeCount(jdbc, submission)).isZero();
            assertThat(status(jdbc, submission)).isEqualTo("ANALYSIS_READY");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM recipe_photo p JOIN recipe r ON r.id = p.recipe_id"
                                    + " WHERE r.owner_id = ?",
                            Integer.class,
                            owner))
                    .isZero();
            sweeper.sweep(Instant.now().plus(Duration.ofHours(2)));
            assertThat(files(storage, owner)).isEmpty();
        }
    }

    @Test
    void aDraftFieldErrorWithAValidPhotoWritesNothing() {
        try (ApiClient client = newUser(port, "DraftInvalid")) {
            UUID submission = readySubmission(client);
            UUID owner = ownerOf(jdbc, submission);

            Response response = saveWithPhoto(
                    client,
                    submission,
                    saveBody("Paneer curry").replace("\"Paneer curry\"", "\"  \""),
                    Part.photo(TestImages.jpeg(640, 480), "image/jpeg"));

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(recipeCount(jdbc, submission)).isZero();
            assertThat(status(jdbc, submission)).isEqualTo("ANALYSIS_READY");
            assertThat(files(storage, owner)).isEmpty();
        }
    }

    /** Would be refused as PHOTO_UNSUPPORTED_TYPE if it were ever looked at. */
    private static final Part NOT_AN_IMAGE =
            Part.photo("not an image".getBytes(java.nio.charset.StandardCharsets.UTF_8), "image/jpeg");

    @Test
    void anotherUsersOrAnUnreadySubmissionIsRefusedBeforeThePhotoIsLookedAt() {
        try (ApiClient owner = newUser(port, "DraftOwner");
                ApiClient other = newUser(port, "DraftIntruder")) {
            UUID ready = readySubmission(owner);
            Response foreign = saveWithPhoto(other, ready, saveBody("Mine now"), NOT_AN_IMAGE);
            assertThat(foreign.status()).as(foreign.body()).isEqualTo(404);
            assertThat(foreign.code()).isEqualTo("SUBMISSION_NOT_FOUND");
            assertThat(status(jdbc, ready)).isEqualTo("ANALYSIS_READY");

            UUID pending = submit(owner, RECIPE);
            Response early = saveWithPhoto(owner, pending, saveBody("Too soon"), NOT_AN_IMAGE);
            assertThat(early.status()).as(early.body()).isEqualTo(409);
            assertThat(early.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");

            Response saved = saveWithPhoto(owner, ready, saveBody("Paneer curry"));
            assertThat(saved.status()).as(saved.body()).isEqualTo(201);
            Response again = saveWithPhoto(owner, ready, saveBody("Again"), NOT_AN_IMAGE);
            assertThat(again.status()).as(again.body()).isEqualTo(409);
            assertThat(again.code()).isEqualTo("SUBMISSION_ALREADY_SAVED");
        }
    }

    @Test
    void aSecondSaveIsRefusedWithoutASecondPhoto() {
        try (ApiClient client = newUser(port, "DraftTwice")) {
            UUID submission = readySubmission(client);
            UUID owner = ownerOf(jdbc, submission);
            Response first = saveWithPhoto(
                    client, submission, saveBody("First"), Part.photo(TestImages.jpeg(640, 480), "image/jpeg"));
            UUID recipe = UUID.fromString(first.json().path("recipeId").asString());
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();

            Response again = saveWithPhoto(
                    client, submission, saveBody("Second"), Part.photo(TestImages.png(320, 240, false), "image/png"));

            assertThat(again.status()).as(again.body()).isEqualTo(409);
            assertThat(again.code()).isEqualTo("SUBMISSION_ALREADY_SAVED");
            assertThat(again.json().path("recipeId").asString()).isEqualTo(recipe.toString());
            assertThat(photoIdOf(jdbc, recipe)).hasValue(photo);
            assertThat(files(storage, owner)).hasSize(2);
        }
    }
}
