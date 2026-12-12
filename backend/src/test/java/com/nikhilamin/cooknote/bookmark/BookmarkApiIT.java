package com.nikhilamin.cooknote.bookmark;

import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.bookmarksOfRecipe;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.bookmarksOfUser;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.path;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.publicRecipe;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.put;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.save;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.savedIds;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.setVisibility;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Saving, removing and the saved state (006 contracts/bookmarks-api.md, SC-005). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@ExtendWith(OutputCaptureExtension.class)
class BookmarkApiIT {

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

    private static String log(String event, Object recipeId, Object userId) {
        return "event=" + event + " recipeId=" + recipeId + " userId=" + userId;
    }

    private static void assertNoStore(Response response) {
        assertThat(response.header("Cache-Control"))
                .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
    }

    @Test
    void savingAnotherUsersPublicRecipeAnswersTheSavedState(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            clock.advance(Duration.ofDays(2));
            Instant before = clock.instant().truncatedTo(ChronoUnit.MICROS);

            Response response = put(saver.client(), recipe);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertNoStore(response);
            JsonNode body = response.json();
            assertThat(body.propertyNames()).containsExactlyInAnyOrder("recipeId", "saved", "savedAt");
            assertThat(body.path("recipeId").asString()).isEqualTo(recipe.toString());
            assertThat(body.path("saved").asBoolean()).isTrue();
            assertThat(Instant.parse(body.path("savedAt").asString())).isBetween(before, clock.instant());
            assertThat(bookmarksOfUser(jdbc, saver.id())).isEqualTo(1);
            assertThat(output.getAll()).contains(log("BOOKMARK_SAVED", recipe, saver.id()));
        }
    }

    @Test
    void savingAgainKeepsTheFirstTimeAndOneBookmark(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            String first = put(saver.client(), recipe).json().path("savedAt").asString();
            clock.advance(Duration.ofHours(1));

            Response again = put(saver.client(), recipe);

            assertThat(again.status()).isEqualTo(200);
            assertThat(again.json().path("savedAt").asString()).isEqualTo(first);
            assertThat(bookmarksOfRecipe(jdbc, recipe)).isEqualTo(1);
            assertThat(output.getAll()).contains(log("BOOKMARK_ALREADY_SAVED", recipe, saver.id()));
        }
    }

    @Test
    void savingOnesOwnRecipeIsRefused(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook")) {
            UUID open = publicRecipe(jdbc, owner.id(), "Dal");
            UUID closed = insertRecipe(jdbc, owner.id(), "Rice");

            for (UUID recipe : new UUID[] {open, closed}) {
                Response response = put(owner.client(), recipe);

                assertThat(response.status()).as(response.body()).isEqualTo(409);
                assertThat(response.code()).isEqualTo("BOOKMARK_OWN_RECIPE");
                assertThat(response.json().path("detail").asString()).isEqualTo("You can't save your own recipe.");
                assertThat(bookmarksOfRecipe(jdbc, recipe)).isZero();
                assertThat(output.getAll()).contains(log("BOOKMARK_REFUSED_OWN_RECIPE", recipe, owner.id()));
            }
        }
    }

    @Test
    void aPrivateUnknownOrMalformedRecipeIsNotFound(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID closed = insertRecipe(jdbc, owner.id(), "Secret");

            for (Object target : new Object[] {closed, UUID.randomUUID(), "not-a-recipe", "1-1-1-1-1"}) {
                Response response = put(saver.client(), target);

                assertThat(response.status())
                        .as("%s %s", target, response.body())
                        .isEqualTo(404);
                assertThat(response.code()).isEqualTo("RECIPE_NOT_FOUND");
            }
            assertThat(bookmarksOfUser(jdbc, saver.id())).isZero();
            assertThat(output.getAll()).contains(log("BOOKMARK_REFUSED_NOT_FOUND", closed, saver.id()));
        }
    }

    @Test
    void theSavedStateIsTheCallersOwn() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver");
                User other = newUser(port, jdbc, "Other")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            String savedAt = put(saver.client(), recipe).json().path("savedAt").asString();

            Response mine = saver.client().get(path(recipe));
            Response theirs = other.client().get(path(recipe));

            assertThat(mine.status()).as(mine.body()).isEqualTo(200);
            assertNoStore(mine);
            assertThat(mine.json().path("saved").asBoolean()).isTrue();
            assertThat(mine.json().path("savedAt").asString()).isEqualTo(savedAt);
            assertNotSaved(theirs, recipe);
        }
    }

    @Test
    void theStateOfAPrivateUnknownOrMalformedRecipeIsNotSaved() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID closed = insertRecipe(jdbc, owner.id(), "Secret");

            for (Object target : new Object[] {closed, UUID.randomUUID(), "not-a-recipe"}) {
                assertNotSaved(saver.client().get(path(target)), target);
            }
        }
    }

    private static void assertNotSaved(Response response, Object recipeId) {
        assertThat(response.status()).as(response.body()).isEqualTo(200);
        assertThat(response.json().propertyNames()).containsExactlyInAnyOrder("recipeId", "saved", "savedAt");
        assertThat(response.json().path("recipeId").asString()).isEqualTo(recipeId.toString());
        assertThat(response.json().path("saved").asBoolean()).isFalse();
        assertThat(response.json().path("savedAt").isNull()).isTrue();
    }

    @Test
    void everyEndpointNeedsASession() {
        try (User owner = newUser(port, jdbc, "Cook");
                ApiClient visitor = anonymous(port)) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");

            for (Response response : new Response[] {
                visitor.put(path(recipe), null),
                visitor.get(path(recipe)),
                visitor.delete(path(recipe)),
                visitor.get("/api/v1/bookmarks")
            }) {
                assertThat(response.status()).as(response.body()).isEqualTo(401);
                assertThat(response.code()).isEqualTo("NOT_AUTHENTICATED");
            }
            assertThat(bookmarksOfRecipe(jdbc, recipe)).isZero();
        }
    }

    @Test
    void removingDeletesOnlyTheCallersBookmark(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver");
                User other = newUser(port, jdbc, "Other")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            save(saver.client(), recipe);
            save(other.client(), recipe);

            Response response = saver.client().delete(path(recipe));

            assertThat(response.status()).as(response.body()).isEqualTo(204);
            assertNoStore(response);
            assertThat(bookmarksOfUser(jdbc, saver.id())).isZero();
            assertThat(savedIds(saver.client())).isEmpty();
            assertThat(savedIds(other.client())).containsExactly(recipe);
            assertThat(output.getAll()).contains(log("BOOKMARK_REMOVED", recipe, saver.id()));
        }
    }

    @Test
    void removingWhatIsNotSavedSucceedsAndChangesNothing(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver");
                User other = newUser(port, jdbc, "Other")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            save(other.client(), recipe);

            assertThat(saver.client().delete(path(recipe)).status()).isEqualTo(204);
            assertThat(saver.client().delete(path(recipe)).status()).isEqualTo(204);
            assertThat(saver.client().delete(path(UUID.randomUUID())).status()).isEqualTo(204);
            assertThat(saver.client().delete(path("not-a-recipe")).status()).isEqualTo(204);

            assertThat(bookmarksOfRecipe(jdbc, recipe)).isEqualTo(1);
            assertThat(output.getAll()).contains(log("BOOKMARK_REMOVE_NOTHING", recipe, saver.id()));
        }
    }

    /** Research R9: a user may always remove their own reference. */
    @Test
    void aBookmarkToAPrivateRecipeCanStillBeRemoved() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            save(saver.client(), recipe);
            setVisibility(jdbc, recipe, "PRIVATE", null);

            assertThat(saver.client().delete(path(recipe)).status()).isEqualTo(204);

            assertThat(bookmarksOfRecipe(jdbc, recipe)).isZero();
        }
    }

    /** Spec US2 scenario 4. */
    @Test
    void savingAgainAfterRemovingPutsTheRecipeBackOnTop() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID first = publicRecipe(jdbc, owner.id(), "Dal");
            UUID second = publicRecipe(jdbc, owner.id(), "Rice");
            Instant original = Instant.parse(
                    put(saver.client(), first).json().path("savedAt").asString());
            clock.advance(Duration.ofMinutes(1));
            save(saver.client(), second);
            assertThat(saver.client().delete(path(first)).status()).isEqualTo(204);
            clock.advance(Duration.ofMinutes(1));

            Response again = put(saver.client(), first);

            assertThat(again.status()).isEqualTo(200);
            assertThat(Instant.parse(again.json().path("savedAt").asString())).isAfter(original);
            assertThat(savedIds(saver.client())).containsExactly(first, second);
        }
    }
}
