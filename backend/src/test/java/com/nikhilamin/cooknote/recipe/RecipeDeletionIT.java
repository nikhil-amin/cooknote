package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.snapshot;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.sourceSubmission;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;

/** SC-006: a recipe and everything behind it is deleted atomically. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, RecipeDeletionIT.FailingListenerConfig.class})
class RecipeDeletionIT {

    /** Runs after the real cleanup and fails for the chosen recipes, to prove the rollback. */
    static class FailingListener {
        private final Set<UUID> failFor = ConcurrentHashMap.newKeySet();

        void failFor(UUID recipeId) {
            failFor.add(recipeId);
        }

        @EventListener
        @Order(Ordered.LOWEST_PRECEDENCE)
        public void on(RecipeDeleted event) {
            if (failFor.contains(event.recipeId())) {
                throw new IllegalStateException("simulated failure after cleanup");
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FailingListenerConfig {
        @Bean
        FailingListener failingListener() {
            return new FailingListener();
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private FailingListener failingListener;

    private int count(String table, String column, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, id);
    }

    @Test
    void removesTheRecipeItsSourceSubmissionAndItsAttempts() {
        try (User user = newUser(port, jdbc, "Deleter")) {
            UUID doomed = insertRecipe(jdbc, user.id(), "Doomed");
            UUID source = sourceSubmission(jdbc, doomed);
            UUID kept = insertRecipe(jdbc, user.id(), "Kept");
            UUID keptSource = sourceSubmission(jdbc, kept);
            UUID open = SubmissionTestSupport.submit(user.client(), SubmissionTestSupport.RECIPE);
            String keptBefore = snapshot(jdbc, kept);

            Response response = user.client().delete("/api/v1/recipes/" + doomed);

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertThat(count("recipe", "id", doomed)).isZero();
            assertThat(count("recipe_ingredient", "recipe_id", doomed)).isZero();
            assertThat(count("recipe_step", "recipe_id", doomed)).isZero();
            assertThat(count("submission", "id", source)).isZero();
            assertThat(count("analysis_attempt", "submission_id", source)).isZero();
            assertThat(snapshot(jdbc, kept)).isEqualTo(keptBefore);
            assertThat(count("submission", "id", keptSource)).isEqualTo(1);
            assertThat(count("analysis_attempt", "submission_id", keptSource)).isEqualTo(1);
            assertThat(count("submission", "id", open)).isEqualTo(1);
            assertThat(user.client().get("/api/v1/recipes/" + doomed).status()).isEqualTo(404);
            Response submission = user.client().get("/api/v1/submissions/" + source);
            assertThat(submission.status()).isEqualTo(404);
            assertThat(submission.code()).isEqualTo("SUBMISSION_NOT_FOUND");
            Response again = user.client().delete("/api/v1/recipes/" + doomed);
            assertThat(again.status()).isEqualTo(404);
            assertThat(again.code()).isEqualTo("RECIPE_NOT_FOUND");
        }
    }

    /** 006 FR-012: bookmarks go with the recipe, and stay when the deletion is rolled back. */
    @Test
    void bookmarksAreDeletedWithTheRecipeOrKeptWithIt() {
        try (User owner = newUser(port, jdbc, "Bookmarked");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID doomed = RecipeTestSupport.insertPublicRecipe(jdbc, owner.id(), "Doomed", "VEG", Instant.now());
            UUID survivor = RecipeTestSupport.insertPublicRecipe(jdbc, owner.id(), "Survivor", "VEG", Instant.now());
            for (UUID recipe : List.of(doomed, survivor)) {
                assertThat(saver.client()
                                .put("/api/v1/bookmarks/" + recipe, null)
                                .status())
                        .isEqualTo(200);
            }
            failingListener.failFor(survivor);

            assertThat(owner.client().delete("/api/v1/recipes/" + doomed).status())
                    .isEqualTo(204);
            assertThat(owner.client().delete("/api/v1/recipes/" + survivor).status())
                    .isEqualTo(500);

            assertThat(count("bookmark", "recipe_id", doomed)).isZero();
            assertThat(count("bookmark", "recipe_id", survivor)).isEqualTo(1);
        }
    }

    @Test
    void aFailureDuringDeletionRollsEverythingBack() {
        try (User user = newUser(port, jdbc, "Rollback")) {
            UUID recipe = insertRecipe(jdbc, user.id(), "Survivor");
            UUID source = sourceSubmission(jdbc, recipe);
            String before = snapshot(jdbc, recipe);
            failingListener.failFor(recipe);

            Response response = user.client().delete("/api/v1/recipes/" + recipe);

            assertThat(response.status()).isEqualTo(500);
            assertThat(snapshot(jdbc, recipe)).isEqualTo(before);
            assertThat(count("submission", "id", source)).isEqualTo(1);
            assertThat(count("analysis_attempt", "submission_id", source)).isEqualTo(1);
        }
    }

    @Test
    void ofTwoSimultaneousDeletesOneWinsAndOneFindsNothing() throws Exception {
        try (User user = newUser(port, jdbc, "Double");
                ApiClient secondTab = RecipeTestSupport.anotherClient(port, jdbc, user.id());
                ExecutorService pool = Executors.newFixedThreadPool(2)) {
            user.client().get("/api/v1/session");
            secondTab.get("/api/v1/session");

            for (int run = 0; run < 10; run++) {
                UUID recipe = insertRecipe(jdbc, user.id(), "Contested");
                String path = "/api/v1/recipes/" + recipe;
                CountDownLatch go = new CountDownLatch(1);
                Future<Response> first = pool.submit(() -> {
                    go.await();
                    return user.client().delete(path);
                });
                Future<Response> second = pool.submit(() -> {
                    go.await();
                    return secondTab.delete(path);
                });
                go.countDown();

                assertThat(List.of(
                                first.get(30, TimeUnit.SECONDS).status(),
                                second.get(30, TimeUnit.SECONDS).status()))
                        .containsExactlyInAnyOrder(204, 404);
                assertThat(count("recipe", "id", recipe)).isZero();
            }
        }
    }
}
