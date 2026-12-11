package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.editBody;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.snapshot;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Making a recipe public and private (005 FR-002–FR-006; contracts/recipes-api.md). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@ExtendWith(OutputCaptureExtension.class)
class RecipeVisibilityIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static Response change(ApiClient client, Object id, String visibility) {
        return client.put("/api/v1/recipes/" + id + "/visibility", Map.of("visibility", visibility));
    }

    private Instant publishedAt(UUID id) {
        Timestamp time = jdbc.queryForObject("SELECT published_at FROM recipe WHERE id = ?", Timestamp.class, id);
        return time == null ? null : time.toInstant();
    }

    @Test
    void publishingSetsThePublishedTimeAndLogsOnlyIds(CapturedOutput output) {
        try (User user = newUser(port, jdbc, "Publisher")) {
            UUID id = insertRecipe(jdbc, user.id(), "Secret saffron rice");
            clock.advance(Duration.ofDays(3));
            Instant before = clock.instant().truncatedTo(ChronoUnit.MICROS);

            Response response = change(user.client(), id, "PUBLIC");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            JsonNode body = response.json();
            assertThat(body.propertyNames()).containsExactlyInAnyOrder("id", "visibility", "publishedAt");
            assertThat(body.path("id").asString()).isEqualTo(id.toString());
            assertThat(body.path("visibility").asString()).isEqualTo("PUBLIC");
            Instant published = Instant.parse(body.path("publishedAt").asString());
            assertThat(published).isBetween(before, clock.instant());
            assertThat(published.getNano() % 1000).isZero();
            assertThat(publishedAt(id)).isEqualTo(published);
            JsonNode details = user.client().get("/api/v1/recipes/" + id).json();
            assertThat(details.path("visibility").asString()).isEqualTo("PUBLIC");
            assertThat(Instant.parse(details.path("publishedAt").asString())).isEqualTo(published);
            assertThat(output.getAll())
                    .contains("event=RECIPE_PUBLISHED recipeId=" + id + " userId=" + user.id())
                    .doesNotContain("Secret saffron rice");
        }
    }

    @Test
    void publishingAgainKeepsTheFirstTime(CapturedOutput output) {
        try (User user = newUser(port, jdbc, "Twice")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            String first = change(user.client(), id, "PUBLIC")
                    .json()
                    .path("publishedAt")
                    .asString();
            clock.advance(Duration.ofDays(1));

            Response again = change(user.client(), id, "PUBLIC");

            assertThat(again.status()).isEqualTo(200);
            assertThat(again.json().path("publishedAt").asString()).isEqualTo(first);
            assertThat(publishedAt(id)).isEqualTo(Instant.parse(first));
            assertThat(output.getAll()).contains("event=RECIPE_VISIBILITY_UNCHANGED recipeId=" + id);
        }
    }

    /** FR-004, spec Q3: a visibility change is not an edit. */
    @Test
    void aVisibilityChangeLeavesContentVersionAndUpdatedTimeAlone() {
        try (User user = newUser(port, jdbc, "NotAnEdit")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            JsonNode before = user.client().get("/api/v1/recipes/" + id).json();
            clock.advance(Duration.ofHours(2));

            assertThat(change(user.client(), id, "PUBLIC").status()).isEqualTo(200);

            JsonNode after = user.client().get("/api/v1/recipes/" + id).json();
            for (String member : before.propertyNames()) {
                if (!member.equals("visibility") && !member.equals("publishedAt")) {
                    assertThat(after.path(member)).as(member).isEqualTo(before.path(member));
                }
            }

            // An edit started before publishing still saves, and does not revert the visibility.
            Response edit = user.client()
                    .put(
                            "/api/v1/recipes/" + id,
                            editBody("Edited", before.path("version").asLong()));

            assertThat(edit.status()).as(edit.body()).isEqualTo(200);
            assertThat(edit.json().path("visibility").asString()).isEqualTo("PUBLIC");
            assertThat(jdbc.queryForObject("SELECT visibility FROM recipe WHERE id = ?", String.class, id))
                    .isEqualTo("PUBLIC");
        }
    }

    @ParameterizedTest(name = "{0} is {1}")
    @CsvSource(
            delimiter = '|',
            value = {
                "{}                          | REQUIRED",
                "{\"visibility\": null}      | REQUIRED",
                "{\"visibility\": \"HIDDEN\"} | INVALID",
                "{\"visibility\": \"public\"} | INVALID"
            })
    void aMissingOrUnknownVisibilityIsRefused(String body, String code) {
        try (User user = newUser(port, jdbc, "BadValue")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            String before = snapshot(jdbc, id);

            Response response = user.client().put("/api/v1/recipes/" + id + "/visibility", body);

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            JsonNode error = response.json().path("errors").get(0);
            assertThat(error.path("field").asString()).isEqualTo("visibility");
            assertThat(error.path("code").asString()).isEqualTo(code);
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
        }
    }

    /** SC-006: only the owner can change visibility. */
    @Test
    void anotherUsersUnknownAndMalformedIdsAreNotFound() {
        try (User owner = newUser(port, jdbc, "Owner");
                User other = newUser(port, jdbc, "Intruder")) {
            UUID id = insertRecipe(jdbc, owner.id(), "Dal");
            String before = snapshot(jdbc, id);

            for (Object target : new Object[] {id, UUID.randomUUID(), "not-a-recipe"}) {
                Response response = change(other.client(), target, "PUBLIC");

                assertThat(response.status()).as("%s", target).isEqualTo(404);
                assertThat(response.code()).isEqualTo("RECIPE_NOT_FOUND");
            }
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
        }
    }

    @Test
    void makingPrivateClearsThePublishedTime(CapturedOutput output) {
        try (User user = newUser(port, jdbc, "Hider")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            assertThat(change(user.client(), id, "PUBLIC").status()).isEqualTo(200);

            Response response = change(user.client(), id, "PRIVATE");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().path("visibility").asString()).isEqualTo("PRIVATE");
            assertThat(response.json().path("publishedAt").isNull()).isTrue();
            assertThat(publishedAt(id)).isNull();
            assertThat(output.getAll()).contains("event=RECIPE_MADE_PRIVATE recipeId=" + id + " userId=" + user.id());
        }
    }

    @Test
    void makingAPrivateRecipePrivateChangesNothing(CapturedOutput output) {
        try (User user = newUser(port, jdbc, "Already")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            String before = snapshot(jdbc, id);

            Response response = change(user.client(), id, "PRIVATE");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("publishedAt").isNull()).isTrue();
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
            assertThat(output.getAll()).contains("event=RECIPE_VISIBILITY_UNCHANGED recipeId=" + id);
        }
    }

    /** Spec Q1, US3 scenario 6: republishing is a new publication, at the top of Explore. */
    @Test
    void republishingGetsANewTimeAndTheTopOfExplore() {
        // Other tests publish with a later clock; they must not outrank this one.
        jdbc.update("UPDATE recipe SET visibility = 'PRIVATE', published_at = NULL WHERE visibility = 'PUBLIC'");
        try (User user = newUser(port, jdbc, "Again")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            UUID other = insertRecipe(jdbc, user.id(), "Rice");
            Instant first = Instant.parse(change(user.client(), id, "PUBLIC")
                    .json()
                    .path("publishedAt")
                    .asString());
            clock.advance(Duration.ofHours(1));
            assertThat(change(user.client(), other, "PUBLIC").status()).isEqualTo(200);
            assertThat(change(user.client(), id, "PRIVATE").status()).isEqualTo(200);
            clock.advance(Duration.ofHours(1));

            Instant second = Instant.parse(change(user.client(), id, "PUBLIC")
                    .json()
                    .path("publishedAt")
                    .asString());

            assertThat(second).isAfter(first.plus(Duration.ofMinutes(100)));
            assertThat(user.client()
                            .get("/api/v1/public/recipes")
                            .json()
                            .path("items")
                            .get(0)
                            .path("id")
                            .asString())
                    .isEqualTo(id.toString());
        }
    }

    @Test
    void theOwnerKeepsFullAccessAfterMakingARecipePrivate() {
        try (User user = newUser(port, jdbc, "Mine")) {
            UUID id = insertRecipe(jdbc, user.id(), "Dal");
            assertThat(change(user.client(), id, "PUBLIC").status()).isEqualTo(200);
            assertThat(change(user.client(), id, "PRIVATE").status()).isEqualTo(200);
            String path = "/api/v1/recipes/" + id;

            assertThat(user.client().get(path).status()).isEqualTo(200);
            assertThat(user.client().put(path, editBody("Still mine", 0)).status())
                    .isEqualTo(200);
            assertThat(user.client().delete(path).status()).isEqualTo(204);
        }
    }

    /** A visibility change and a delete at the same moment never fail with a server error. */
    @Test
    void aVisibilityChangeRacingADeleteEndsInADeletedRecipe() throws Exception {
        try (User user = newUser(port, jdbc, "Racer");
                ApiClient second = RecipeTestSupport.anotherClient(port, jdbc, user.id());
                ExecutorService threads = Executors.newFixedThreadPool(2)) {
            for (int run = 0; run < 20; run++) {
                UUID id = insertRecipe(jdbc, user.id(), "Dal " + run);
                CountDownLatch start = new CountDownLatch(1);
                Future<Response> publish = threads.submit(() -> {
                    start.await();
                    return change(user.client(), id, "PUBLIC");
                });
                Future<Response> delete = threads.submit(() -> {
                    start.await();
                    return second.delete("/api/v1/recipes/" + id);
                });

                start.countDown();

                assertThat(delete.get().status()).isEqualTo(204);
                assertThat(publish.get().status()).as(publish.get().body()).isIn(200, 404);
                assertThat(jdbc.queryForObject("SELECT count(*) FROM recipe WHERE id = ?", Integer.class, id))
                        .isZero();
            }
        }
    }

    @Test
    void aVisitorCannotChangeVisibility() {
        try (User owner = newUser(port, jdbc, "Locked");
                ApiClient visitor = anonymous(port)) {
            UUID id = insertRecipe(jdbc, owner.id(), "Dal");
            String before = snapshot(jdbc, id);

            assertThat(change(visitor, id, "PUBLIC").status()).isEqualTo(401);
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
        }
    }

    /** 006 FR-011: making a recipe private removes its bookmarks; the answer is as before. */
    @Test
    void makingPrivateRemovesTheBookmarks() {
        try (User owner = newUser(port, jdbc, "Saved");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID id = insertRecipe(jdbc, owner.id(), "Dal");
            assertThat(change(owner.client(), id, "PUBLIC").status()).isEqualTo(200);
            assertThat(saver.client().put("/api/v1/bookmarks/" + id, null).status())
                    .isEqualTo(200);

            Response response = change(owner.client(), id, "PRIVATE");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().propertyNames()).containsExactlyInAnyOrder("id", "visibility", "publishedAt");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM bookmark WHERE recipe_id = ?", Integer.class, id))
                    .isZero();
        }
    }
}
