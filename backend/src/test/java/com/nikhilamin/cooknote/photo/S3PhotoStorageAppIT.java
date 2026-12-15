package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.displayPath;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.fetch;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoIdOf;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.putPhoto;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.servedImage;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.thumbnailPath;
import static com.nikhilamin.cooknote.photo.S3MockSupport.keys;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.PASSWORD;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Fetched;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * The whole application with photos in S3 (a local look-alike) and PostgreSQL: the same privacy,
 * caching and cleanup rules as with local files.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class, S3PhotoStorageAppIT.FixedIds.class})
class S3PhotoStorageAppIT {

    private static final S3Client CLIENT = S3MockSupport.client();
    private static final String BUCKET = S3MockSupport.newBucket(CLIENT);

    /** Hands out the photo ID a test names for its next upload, otherwise a random one. */
    static class NextPhotoId implements Supplier<UUID> {
        private final AtomicReference<@Nullable UUID> next = new AtomicReference<>();

        void set(UUID id) {
            next.set(id);
        }

        @Override
        public UUID get() {
            UUID named = next.getAndSet(null);
            return named != null ? named : UUID.randomUUID();
        }
    }

    @TestConfiguration
    static class FixedIds {
        @Bean
        @Primary
        NextPhotoId testPhotoIdGenerator() {
            return new NextPhotoId();
        }
    }

    @DynamicPropertySource
    static void s3(DynamicPropertyRegistry registry) {
        registry.add("cooknote.photos.storage", () -> "s3");
        registry.add("cooknote.photos.s3.bucket", () -> BUCKET);
        registry.add("cooknote.photos.s3.region", () -> S3MockSupport.REGION);
        registry.add("cooknote.photos.s3.endpoint", S3MockSupport::endpoint);
    }

    @AfterAll
    static void stop() {
        CLIENT.close();
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoSweeper sweeper;

    @Autowired
    private NextPhotoId nextPhotoId;

    @Autowired
    private PhotoStorage storage;

    private static void setVisibility(User owner, UUID recipe, String visibility) {
        Response response =
                owner.client().put("/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", visibility));
        assertThat(response.status()).as(response.body()).isEqualTo(200);
    }

    private static void assertNotFound(Fetched fetched) {
        assertThat(fetched.status()).isEqualTo(404);
        assertThat(fetched.text()).contains("PHOTO_NOT_FOUND");
    }

    private static UUID upload(User owner, JdbcTemplate jdbc, UUID recipe) {
        Response response = putPhoto(owner.client(), recipe, TestImages.jpeg(320, 240), "image/jpeg");
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        return photoIdOf(jdbc, recipe).orElseThrow();
    }

    @Test
    void theApplicationUsesTheS3Store() {
        assertThat(storage).isInstanceOf(S3PhotoStorage.class);
    }

    @Test
    void aPrivatePhotoIsServedToItsOwnerOnlyAndWithNoCaching() {
        try (User owner = newUser(port, jdbc, "S3Private");
                User other = newUser(port, jdbc, "S3Other")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID photo = upload(owner, jdbc, recipe);

            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id())).hasSize(2);
            Fetched display = fetch(port, displayPath(photo), owner.client());
            servedImage(display);
            servedImage(fetch(port, thumbnailPath(photo), owner.client()));
            assertThat(display.header("Cache-Control")).hasValue("private, no-store");
            assertNotFound(fetch(port, displayPath(photo), other.client()));
            assertNotFound(fetch(port, thumbnailPath(photo), null));
        }
    }

    @Test
    void publishingAndUnpublishingChangesWhoSeesThePhoto() {
        try (User owner = newUser(port, jdbc, "S3Publish");
                User other = newUser(port, jdbc, "S3Viewer")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID photo = upload(owner, jdbc, recipe);

            setVisibility(owner, recipe, "PUBLIC");
            Fetched anonymous = fetch(port, displayPath(photo), null);
            servedImage(anonymous);
            servedImage(fetch(port, displayPath(photo), other.client()));
            assertThat(anonymous.header("Cache-Control")).hasValue("private, max-age=300");

            setVisibility(owner, recipe, "PRIVATE");
            assertNotFound(fetch(port, displayPath(photo), other.client()));
            assertNotFound(fetch(port, displayPath(photo), null));
            servedImage(fetch(port, displayPath(photo), owner.client()));
        }
    }

    @Test
    void replacingAPhotoRemovesTheOldObjects() {
        try (User owner = newUser(port, jdbc, "S3Replace")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID old = upload(owner, jdbc, recipe);

            UUID replacement = upload(owner, jdbc, recipe);

            assertThat(replacement).isNotEqualTo(old);
            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id()))
                    .allMatch(key -> key.contains(replacement.toString()))
                    .hasSize(2);
            assertNotFound(fetch(port, displayPath(old), owner.client()));
        }
    }

    @Test
    void deletingTheRecipeLeavesNoObjectsAfterCommit() {
        try (User owner = newUser(port, jdbc, "S3RecipeGone")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Doomed");
            UUID kept = insertRecipe(jdbc, owner.id(), "Kept");
            upload(owner, jdbc, recipe);
            UUID keptPhoto = upload(owner, jdbc, kept);

            assertThat(owner.client().delete("/api/v1/recipes/" + recipe).status())
                    .isEqualTo(204);

            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id() + "/" + recipe))
                    .isEmpty();
            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id())).hasSize(2);
            servedImage(fetch(port, displayPath(keptPhoto), owner.client()));
        }
    }

    @Test
    void deletingTheAccountLeavesNoObjectsAfterCommit() {
        try (User leaver = newUser(port, jdbc, "S3Leaver");
                User stayer = newUser(port, jdbc, "S3Stayer")) {
            upload(leaver, jdbc, insertRecipe(jdbc, leaver.id(), "One"));
            upload(leaver, jdbc, insertRecipe(jdbc, leaver.id(), "Two"));
            upload(stayer, jdbc, insertRecipe(jdbc, stayer.id(), "Mine"));

            Response response = leaver.client().post("/api/v1/account/deletion", Map.of("password", PASSWORD));

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertThat(keys(CLIENT, BUCKET, "photos/" + leaver.id())).isEmpty();
            assertThat(keys(CLIENT, BUCKET, "photos/" + stayer.id())).hasSize(2);
        }
    }

    @Test
    void aSaveThatRollsBackLeavesNoObject() {
        try (User owner = newUser(port, jdbc, "S3Rollback")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            UUID elsewhere = insertRecipe(jdbc, owner.id(), "Other dal");
            UUID clash = UUID.randomUUID();
            jdbc.update(
                    "INSERT INTO recipe_photo (recipe_id, id, width, height, created_at) VALUES (?, ?, 10, 10, ?)",
                    elsewhere,
                    clash,
                    Timestamp.from(Instant.now()));
            nextPhotoId.set(clash);

            Response response = putPhoto(owner.client(), recipe, TestImages.jpeg(640, 480), "image/jpeg");

            assertThat(response.status()).as(response.body()).isEqualTo(500);
            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id())).isEmpty();
        }
    }

    @Test
    void theSweepRemovesAnOrphanObjectOlderThanTheGracePeriod() {
        try (User owner = newUser(port, jdbc, "S3Swept")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Kept");
            UUID photo = upload(owner, jdbc, recipe);
            UUID orphanRecipe = UUID.randomUUID();
            UUID orphan = UUID.randomUUID();
            S3MockSupport.put(
                    CLIENT,
                    BUCKET,
                    "photos/" + owner.id() + "/" + orphanRecipe + "/" + orphan + "-display.webp",
                    TestImages.webp(8, 8));

            sweeper.sweep(Instant.now().plus(Duration.ofHours(2)));

            assertThat(keys(CLIENT, BUCKET, "photos/" + owner.id()))
                    .hasSize(2)
                    .allMatch(key -> key.contains(photo.toString()));
        }
    }
}
