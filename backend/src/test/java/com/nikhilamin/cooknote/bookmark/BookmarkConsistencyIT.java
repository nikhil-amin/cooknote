package com.nikhilamin.cooknote.bookmark;

import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.bookmarksOfRecipe;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.bookmarksOfUser;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.publicRecipe;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.put;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.save;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.savedIds;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** No bookmark ever points at a recipe its user cannot see (006 FR-011–FR-014, SC-003, SC-004). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@ExtendWith(OutputCaptureExtension.class)
class BookmarkConsistencyIT {

    private static final int ROUNDS = 20;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private static Response change(ApiClient client, UUID recipe, String visibility) {
        return client.put("/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", visibility));
    }

    private static String removedLog(UUID recipe, UUID owner) {
        return "event=BOOKMARKS_REMOVED_RECIPE_PRIVATE recipeId=" + recipe + " userId=" + owner;
    }

    @Test
    void makingPrivateRemovesEveryBookmarkAndRepublishingRestoresNone(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User first = newUser(port, jdbc, "Saver");
                User second = newUser(port, jdbc, "Saver")) {
            UUID hidden = publicRecipe(jdbc, owner.id(), "Dal");
            UUID kept = publicRecipe(jdbc, owner.id(), "Rice");
            for (User saver : new User[] {first, second}) {
                save(saver.client(), hidden);
                save(saver.client(), kept);
            }

            assertThat(change(owner.client(), hidden, "PRIVATE").status()).isEqualTo(200);

            assertThat(bookmarksOfRecipe(jdbc, hidden)).isZero();
            assertThat(savedIds(first.client())).containsExactly(kept);
            assertThat(savedIds(second.client())).containsExactly(kept);
            assertThat(output.getAll()).contains(removedLog(hidden, owner.id()) + " count=2");

            assertThat(change(owner.client(), hidden, "PUBLIC").status()).isEqualTo(200);

            assertThat(bookmarksOfRecipe(jdbc, hidden)).isZero();
            assertThat(savedIds(first.client())).containsExactly(kept);
        }
    }

    @Test
    void askingForPublicAgainRemovesNothing(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            save(saver.client(), recipe);

            assertThat(change(owner.client(), recipe, "PUBLIC").status()).isEqualTo(200);

            assertThat(bookmarksOfRecipe(jdbc, recipe)).isEqualTo(1);
            assertThat(output.getAll()).doesNotContain(removedLog(recipe, owner.id()));
        }
    }

    @Test
    void makingARecipeNobodySavedPrivateWorks(CapturedOutput output) {
        try (User owner = newUser(port, jdbc, "Cook")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");

            assertThat(change(owner.client(), recipe, "PRIVATE").status()).isEqualTo(200);

            assertThat(output.getAll()).contains(removedLog(recipe, owner.id()) + " count=0");
        }
    }

    /** SC-003: recipe deletion, then the creator's account deletion. */
    @Test
    void deletingARecipeOrItsCreatorRemovesTheBookmarks() {
        try (User owner = newUser(port, jdbc, "Cook");
                User another = newUser(port, jdbc, "Cook");
                User first = newUser(port, jdbc, "Saver");
                User second = newUser(port, jdbc, "Saver")) {
            UUID deleted = publicRecipe(jdbc, owner.id(), "Dal");
            UUID goesWithAccount = publicRecipe(jdbc, owner.id(), "Rice");
            UUID unaffected = publicRecipe(jdbc, another.id(), "Soup");
            for (User saver : new User[] {first, second}) {
                save(saver.client(), deleted);
                save(saver.client(), goesWithAccount);
                save(saver.client(), unaffected);
            }

            assertThat(owner.client().delete("/api/v1/recipes/" + deleted).status())
                    .isEqualTo(204);

            assertThat(bookmarksOfRecipe(jdbc, deleted)).isZero();
            assertThat(bookmarksOfRecipe(jdbc, goesWithAccount)).isEqualTo(2);

            deleteAccount(owner);

            assertThat(bookmarksOfRecipe(jdbc, goesWithAccount)).isZero();
            assertThat(savedIds(first.client())).containsExactly(unaffected);
            assertThat(savedIds(second.client())).containsExactly(unaffected);
        }
    }

    @Test
    void deletingTheSaversAccountRemovesOnlyTheirBookmarks() {
        try (User owner = newUser(port, jdbc, "Cook");
                User leaving = newUser(port, jdbc, "Saver");
                User staying = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dal");
            save(leaving.client(), recipe);
            save(staying.client(), recipe);

            deleteAccount(leaving);

            assertThat(bookmarksOfUser(jdbc, leaving.id())).isZero();
            assertThat(savedIds(staying.client())).containsExactly(recipe);
            assertThat(owner.client().get("/api/v1/recipes/" + recipe).status()).isEqualTo(200);
        }
    }

    private static void deleteAccount(User user) {
        assertThat(user.client()
                        .post("/api/v1/account/deletion", Map.of("password", RecipeTestSupport.PASSWORD))
                        .status())
                .isEqualTo(204);
    }

    @Test
    void aSaveRacingMakePrivateLeavesNoBookmark() throws Exception {
        race(owner -> recipe -> change(owner, recipe, "PRIVATE"), 200);
    }

    @Test
    void aSaveRacingADeleteLeavesNoBookmark() throws Exception {
        race(owner -> recipe -> owner.delete("/api/v1/recipes/" + recipe), 204);
    }

    /** Saves a recipe at the same moment as the owner takes it away, over and over. */
    private void race(Function<ApiClient, Function<UUID, Response>> takeAway, int expectedStatus) throws Exception {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver");
                ExecutorService threads = Executors.newFixedThreadPool(2)) {
            owner.client().get("/api/v1/session");
            saver.client().get("/api/v1/session");
            for (int round = 0; round < ROUNDS; round++) {
                UUID recipe = publicRecipe(jdbc, owner.id(), "Contested " + round);
                CountDownLatch go = new CountDownLatch(1);
                Future<Response> saving = threads.submit(() -> {
                    go.await();
                    return put(saver.client(), recipe);
                });
                Future<Response> removing = threads.submit(() -> {
                    go.await();
                    return takeAway.apply(owner.client()).apply(recipe);
                });

                go.countDown();

                Response removed = removing.get(30, TimeUnit.SECONDS);
                Response saved = saving.get(30, TimeUnit.SECONDS);
                assertThat(removed.status()).as(removed.body()).isEqualTo(expectedStatus);
                assertThat(saved.status()).as(saved.body()).isIn(200, 404);
                assertThat(bookmarksOfRecipe(jdbc, recipe))
                        .as("round %d", round)
                        .isZero();
            }
        }
    }
}
