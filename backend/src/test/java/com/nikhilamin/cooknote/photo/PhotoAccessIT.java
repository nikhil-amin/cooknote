package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoIdOf;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.putPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Fetched;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Who may fetch a photo, as visibility changes over time, and what a served image carries
 * (contracts/photos-api.md {@code GET /photos/…}, spec US4, FR-013 to FR-015, SC-005, SC-007).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class PhotoAccessIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    @Autowired
    private MutableTestClock.MutableClock clock;

    @org.junit.jupiter.api.AfterEach
    void resetClock() {
        clock.reset();
    }

    private static void setVisibility(User owner, UUID recipe, String visibility) {
        Response response =
                owner.client().put("/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", visibility));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    /** A refusal, without the request path that problem details carry as {@code instance}. */
    private static String refusal(Fetched fetched) {
        assertThat(fetched.status()).as(fetched.text()).isEqualTo(404);
        assertThat(fetched.header("Content-Type")).hasValue("application/problem+json");
        ObjectNode body = (ObjectNode) JSON.readTree(fetched.text());
        body.remove("instance");
        return body.toString();
    }

    @Test
    void theFullCallerAndVisibilityMatrix() {
        try (User owner = newUser(port, jdbc, "MatrixOwner");
                User other = newUser(port, jdbc, "MatrixOther")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);
            List<Function<UUID, String>> variants =
                    List.of(PhotoTestSupport::displayPath, PhotoTestSupport::thumbnailPath);
            List<@Nullable ApiClient> strangers = new ArrayList<>();
            strangers.add(null);
            strangers.add(other.client());

            for (Function<UUID, String> variant : variants) {
                // Private: only the owner.
                servedImage(fetch(port, variant.apply(photo), owner.client()));
                for (ApiClient stranger : strangers) {
                    assertThat(fetch(port, variant.apply(photo), stranger).status())
                            .isEqualTo(404);
                }
            }

            setVisibility(owner, recipe, "PUBLIC");
            for (Function<UUID, String> variant : variants) {
                servedImage(fetch(port, variant.apply(photo), owner.client()));
                for (ApiClient stranger : strangers) {
                    servedImage(fetch(port, variant.apply(photo), stranger));
                }
            }

            setVisibility(owner, recipe, "PRIVATE");
            for (Function<UUID, String> variant : variants) {
                servedImage(fetch(port, variant.apply(photo), owner.client()));
                for (ApiClient stranger : strangers) {
                    assertThat(fetch(port, variant.apply(photo), stranger).status())
                            .isEqualTo(404);
                }
            }
        }
    }

    @Test
    void everyRefusalIsTheSameAsAnUnknownPhoto() {
        try (User owner = newUser(port, jdbc, "SameOwner");
                User other = newUser(port, jdbc, "SameOther")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);
            String unknown = refusal(fetch(port, displayPath(UUID.randomUUID()), null));

            assertThat(refusal(fetch(port, displayPath(photo), null))).isEqualTo(unknown);
            assertThat(refusal(fetch(port, thumbnailPath(photo), other.client())))
                    .isEqualTo(unknown);
            assertThat(refusal(fetch(port, "/api/v1/photos/12345/display", owner.client())))
                    .isEqualTo(unknown);
            assertThat(refusal(fetch(port, "/api/v1/photos/" + photo + "/original", owner.client())))
                    .isEqualTo(unknown);
        }
    }

    @Test
    void aReplacedPhotosOldAddressIsRefusedEvenToTheOwner() {
        try (User owner = newUser(port, jdbc, "OldAddress")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            setVisibility(owner, recipe, "PUBLIC");
            putPhoto(owner.client(), recipe, TestImages.jpeg(320, 240), "image/jpeg");
            UUID old = photoIdOf(jdbc, recipe).orElseThrow();
            String unknown = refusal(fetch(port, displayPath(UUID.randomUUID()), null));

            putPhoto(owner.client(), recipe, TestImages.jpeg(320, 240), "image/jpeg");

            assertThat(refusal(fetch(port, displayPath(old), owner.client()))).isEqualTo(unknown);
            assertThat(refusal(fetch(port, thumbnailPath(old), null))).isEqualTo(unknown);
        }
    }

    @Test
    void servedImagesCarryExactlyTheContractHeaders() {
        try (User owner = newUser(port, jdbc, "Headers")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID photo = insertPhoto(jdbc, storage, owner.id(), recipe);

            Fetched privateImage = fetch(port, displayPath(photo), owner.client());
            setVisibility(owner, recipe, "PUBLIC");
            Fetched publicImage = fetch(port, thumbnailPath(photo), null);

            assertThat(privateImage.header("Cache-Control")).hasValue("private, no-store");
            assertThat(publicImage.header("Cache-Control")).hasValue("private, max-age=300");
            for (Fetched image : List.of(privateImage, publicImage)) {
                byte[] bytes = servedImage(image);
                assertThat(image.header("Content-Length")).hasValue(Integer.toString(bytes.length));
                assertThat(image.header("X-Content-Type-Options")).hasValue("nosniff");
                for (String absent : List.of("ETag", "Last-Modified", "Expires", "Pragma", "Set-Cookie")) {
                    assertThat(image.header(absent)).as(absent).isEmpty();
                }
            }
        }
    }

    @Test
    void aServedImageCarriesNoMetadataFromTheUpload() {
        try (User owner = newUser(port, jdbc, "Metadata")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            byte[] upload = TestImages.jpegWithExif(TestImages.quadrants(640, 480, false), 1);
            assertThat(TestImages.contains(upload, TestImages.CAMERA_MAKE)).isTrue();

            Response response = putPhoto(owner.client(), recipe, upload, "image/jpeg");
            assertThat(response.status()).as(response.body()).isEqualTo(200);
            UUID photo = photoIdOf(jdbc, recipe).orElseThrow();

            for (String path : List.of(displayPath(photo), thumbnailPath(photo))) {
                byte[] served = servedImage(fetch(port, path, owner.client()));
                assertThat(TestImages.contains(served, TestImages.CAMERA_MAKE)).isFalse();
                assertThat(TestImages.webpChunkTypes(served)).doesNotContain("EXIF", "XMP ", "ICCP");
            }
        }
    }

    @Test
    void noResponseExposesTheFileNameUploadTimeOrOwner() {
        try (User owner = newUser(port, jdbc, "Exposure")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            setVisibility(owner, recipe, "PUBLIC");
            String fileName = "kitchen-secret-file-name-4711.jpg";
            clock.advance(java.time.Duration.ofMinutes(7));

            Response change = PhotoTestSupport.multipart(
                    owner.client(),
                    "PUT",
                    "/api/v1/recipes/" + recipe + "/photo",
                    Part.photo(TestImages.jpeg(320, 240), "image/jpeg", fileName));
            assertThat(change.status()).as(change.body()).isEqualTo(200);
            String createdAt = jdbc.queryForObject(
                    "SELECT to_char(created_at AT TIME ZONE 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS') FROM recipe_photo"
                            + " WHERE recipe_id = ?",
                    String.class,
                    recipe);
            String username =
                    jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, owner.id());

            List<String> bodies = List.of(
                    change.json().path("photo").toString(),
                    owner.client()
                            .get("/api/v1/recipes/" + recipe)
                            .json()
                            .path("photo")
                            .toString(),
                    owner.client()
                            .get("/api/v1/recipes")
                            .json()
                            .path("items")
                            .path(0)
                            .path("photo")
                            .toString(),
                    owner.client().get("/api/v1/public/recipes/" + recipe).body(),
                    owner.client().get("/api/v1/public/recipes").body(),
                    owner.client()
                            .get("/api/v1/public/profiles/" + username + "/recipes")
                            .body());
            for (String body : bodies) {
                assertThat(body)
                        .doesNotContain(fileName)
                        .doesNotContain("kitchen-secret")
                        .doesNotContain(owner.id().toString())
                        .doesNotContain(createdAt);
            }
        }
    }
}
