package com.nikhilamin.cooknote.photo;

import static com.nikhilamin.cooknote.photo.PhotoTestSupport.files;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoIdOf;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.photoRows;
import static com.nikhilamin.cooknote.photo.PhotoTestSupport.putPhoto;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anotherClient;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Photo changes that race each other, race recipe deletion, or fail after their files were written
 * (spec FR-005, research R9, R11): the database ends with at most one photo and no file outlives it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class, PhotoSaveConcurrencyIT.FixedIds.class})
class PhotoSaveConcurrencyIT {

    /** Photo IDs are random unless a test names the next one. */
    static final class NextPhotoId implements Supplier<UUID> {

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

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PhotoStorageProperties storage;

    @Autowired
    private NextPhotoId nextPhotoId;

    @Test
    void twoSimultaneousReplacesLeaveOnePhotoAndItsFilesOnly() throws Exception {
        try (User owner = newUser(port, jdbc, "PhotoRace");
                ApiClient second = anotherClient(port, jdbc, owner.id())) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Dal");
            putPhoto(owner.client(), recipe, TestImages.jpeg(320, 240), "image/jpeg");
            owner.client().get("/api/v1/session");
            second.get("/api/v1/session");
            byte[] first = TestImages.jpeg(640, 480);
            byte[] other = TestImages.png(480, 360, false);

            for (int round = 0; round < 5; round++) {
                CountDownLatch go = new CountDownLatch(1);
                List<Integer> statuses;
                try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                    Future<Response> a = pool.submit(() -> {
                        go.await();
                        return putPhoto(owner.client(), recipe, first, "image/jpeg");
                    });
                    Future<Response> b = pool.submit(() -> {
                        go.await();
                        return putPhoto(second, recipe, other, "image/png");
                    });
                    go.countDown();
                    statuses = List.of(
                            a.get(60, TimeUnit.SECONDS).status(),
                            b.get(60, TimeUnit.SECONDS).status());
                }

                assertThat(statuses).containsOnly(200);
                assertThat(photoRows(jdbc, recipe)).isEqualTo(1);
                UUID winner = photoIdOf(jdbc, recipe).orElseThrow();
                assertThat(files(storage, owner.id()))
                        .containsExactly(
                                recipe + "/" + winner + "-display.webp", recipe + "/" + winner + "-thumbnail.webp");
            }
        }
    }

    @Test
    void aReplaceRacingRecipeDeletionLeavesNothingBehind() throws Exception {
        try (User owner = newUser(port, jdbc, "PhotoDeleteRace");
                ApiClient second = anotherClient(port, jdbc, owner.id())) {
            owner.client().get("/api/v1/session");
            second.get("/api/v1/session");
            byte[] jpeg = TestImages.jpeg(640, 480);

            for (int round = 0; round < 5; round++) {
                UUID recipe = insertRecipe(jdbc, owner.id(), "Doomed dal " + round);
                putPhoto(owner.client(), recipe, TestImages.jpeg(320, 240), "image/jpeg");
                CountDownLatch go = new CountDownLatch(1);
                int replaceStatus;
                int deleteStatus;
                try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                    Future<Response> replace = pool.submit(() -> {
                        go.await();
                        return putPhoto(owner.client(), recipe, jpeg, "image/jpeg");
                    });
                    Future<Response> delete = pool.submit(() -> {
                        go.await();
                        return second.delete("/api/v1/recipes/" + recipe);
                    });
                    go.countDown();
                    replaceStatus = replace.get(60, TimeUnit.SECONDS).status();
                    deleteStatus = delete.get(60, TimeUnit.SECONDS).status();
                }

                assertThat(deleteStatus).isEqualTo(204);
                assertThat(replaceStatus).isIn(200, 404);
                assertThat(photoRows(jdbc, recipe)).isZero();
                assertThat(files(storage, owner.id())).isEmpty();
            }
        }
    }

    @Test
    void filesOfAChangeThatRollsBackAreRemoved() {
        try (User owner = newUser(port, jdbc, "PhotoRollback")) {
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
            assertThat(photoRows(jdbc, recipe)).isZero();
            assertThat(files(storage, owner.id())).isEmpty();
        }
    }
}
