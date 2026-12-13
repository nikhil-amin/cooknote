package com.nikhilamin.cooknote.bookmark;

import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.ids;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.insertBookmark;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.path;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.publicRecipe;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.save;
import static com.nikhilamin.cooknote.bookmark.BookmarkTestSupport.savedIds;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.editBody;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The Saved list: order, paging and live values (006 FR-006–FR-008). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class BookmarkListIT {

    private static final Instant BASE = Instant.parse("2026-06-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.nikhilamin.cooknote.photo.PhotoStorageProperties photoStorage;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static Response list(ApiClient client, String query) {
        return client.get("/api/v1/bookmarks" + query);
    }

    /** Saves {@code count} recipes one minute apart and returns them newest saved first. */
    private List<UUID> saveRecipes(User owner, User saver, int count) {
        List<UUID> newestFirst = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Dish " + n);
            clock.advance(Duration.ofMinutes(1));
            save(saver.client(), recipe);
            newestFirst.addFirst(recipe);
        }
        return newestFirst;
    }

    @Test
    void anEmptyListHasNoItemsAndNoNextPage() {
        try (User saver = newUser(port, jdbc, "Saver")) {
            Response response = list(saver.client(), "");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.json().propertyNames()).containsExactlyInAnyOrder("items", "nextCursor");
            assertThat(response.json().path("items").size()).isZero();
            assertThat(response.json().path("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void listsNewestSavedFirstWithExactlyTheCardFields() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            // Published in one order, saved in the other.
            UUID later = publicRecipe(jdbc, owner.id(), "Published second");
            UUID earlier = publicRecipe(jdbc, owner.id(), "Published first");
            save(saver.client(), earlier);
            clock.advance(Duration.ofMinutes(1));
            save(saver.client(), later);

            JsonNode page = list(saver.client(), "").json();

            assertThat(ids(page)).containsExactly(later, earlier);
            JsonNode card = page.path("items").get(0);
            assertThat(card.propertyNames())
                    .containsExactlyInAnyOrder(
                            "id", "name", "classification", "totalMinutes", "creatorUsername", "photo");
            assertThat(card.path("name").asString()).isEqualTo("Published second");
            assertThat(card.path("classification").asString()).isEqualTo("VEG");
            assertThat(card.path("totalMinutes").asInt()).isEqualTo(30);
            assertThat(card.path("creatorUsername").asString()).isEqualTo(username(owner.id()));
        }
    }

    /** 008 FR-011: saved cards carry the photo member; order and paging are unchanged by photos. */
    @Test
    void cardsCarryThePhotoMemberAndPagingIsUnchanged() {
        try (User owner = newUser(port, jdbc, "PhotoCook");
                User saver = newUser(port, jdbc, "PhotoSaver")) {
            List<UUID> newestFirst = saveRecipes(owner, saver, 5);
            Map<UUID, UUID> photos = new java.util.HashMap<>();
            for (int n = 0; n < newestFirst.size(); n += 2) {
                UUID recipe = newestFirst.get(n);
                photos.put(
                        recipe,
                        com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto(
                                jdbc, photoStorage, owner.id(), recipe));
            }

            List<UUID> all = new ArrayList<>();
            String query = "?size=2";
            for (int page = 0; page < 10; page++) {
                JsonNode body = list(saver.client(), query).json();
                all.addAll(ids(body));
                body.path("items")
                        .forEach(item -> com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                                item, photos.get(UUID.fromString(item.path("id").asString()))));
                if (body.path("nextCursor").isNull()) {
                    break;
                }
                query = "?size=2&cursor=" + body.path("nextCursor").asString();
            }
            assertThat(all).containsExactlyElementsOf(newestFirst);
        }
    }

    private String username(UUID id) {
        return jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, id);
    }

    @Test
    void pagesThroughEveryBookmarkOnceIncludingTies() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            for (int n = 0; n < 11; n++) {
                // Saved times repeat, so the recipe ID has to break ties.
                insertBookmark(jdbc, saver.id(), publicRecipe(jdbc, owner.id(), "Dish " + n), BASE.plusSeconds(n / 4));
            }
            List<UUID> expected = jdbc.queryForList(
                    "SELECT recipe_id FROM bookmark WHERE user_id = ? ORDER BY created_at DESC, recipe_id DESC",
                    UUID.class,
                    saver.id());

            List<UUID> all = new ArrayList<>();
            String query = "?size=3";
            for (int page = 0; page < 10; page++) {
                JsonNode body = list(saver.client(), query).json();
                all.addAll(ids(body));
                if (body.path("nextCursor").isNull()) {
                    break;
                }
                assertThat(ids(body)).hasSize(3);
                query = "?size=3&cursor=" + body.path("nextCursor").asString();
            }

            assertThat(all).containsExactlyElementsOf(expected);
        }
    }

    @Test
    void aFullLastPageHasNoNextCursor() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            saveRecipes(owner, saver, 3);

            JsonNode page = list(saver.client(), "?size=3").json();

            assertThat(ids(page)).hasSize(3);
            assertThat(page.path("nextCursor").isNull()).isTrue();
        }
    }

    /** Spec edge case: removing cards between pages neither skips nor repeats a bookmark. */
    @Test
    void removingBetweenPagesSkipsAndRepeatsNothing() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            List<UUID> saved = saveRecipes(owner, saver, 8);
            JsonNode first = list(saver.client(), "?size=3").json();
            assertThat(ids(first)).containsExactlyElementsOf(saved.subList(0, 3));

            // One already shown (including the one the cursor points at) and one not yet shown.
            for (UUID gone : List.of(saved.get(0), saved.get(2), saved.get(4))) {
                assertThat(saver.client().delete(path(gone)).status()).isEqualTo(204);
            }
            JsonNode rest = list(
                            saver.client(),
                            "?size=50&cursor=" + first.path("nextCursor").asString())
                    .json();

            assertThat(ids(rest)).containsExactly(saved.get(3), saved.get(5), saved.get(6), saved.get(7));
        }
    }

    @Test
    void listsOnlyTheCallersBookmarks() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver");
                User other = newUser(port, jdbc, "Other")) {
            UUID mine = publicRecipe(jdbc, owner.id(), "Mine");
            UUID theirs = publicRecipe(jdbc, owner.id(), "Theirs");
            save(saver.client(), mine);
            save(other.client(), theirs);

            assertThat(savedIds(saver.client())).containsExactly(mine);
            assertThat(savedIds(other.client())).containsExactly(theirs);
        }
    }

    /** FR-006: even a stray row cannot show a private recipe. */
    @Test
    void neverListsAPrivateRecipe() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            insertBookmark(jdbc, saver.id(), insertRecipe(jdbc, owner.id(), "Secret"), BASE);

            assertThat(savedIds(saver.client())).isEmpty();
        }
    }

    /** FR-007, FR-PRF-04: a bookmark is a reference, so the card shows what is true now. */
    @Test
    void showsTheCurrentNameDetailsAndUsername() {
        try (User owner = newUser(port, jdbc, "Cook");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = publicRecipe(jdbc, owner.id(), "Old name");
            save(saver.client(), recipe);
            String renamed = ApiClient.uniqueUsername("Renamed");

            assertThat(owner.client()
                            .put("/api/v1/recipes/" + recipe, editBody("New name", 0))
                            .status())
                    .isEqualTo(200);
            assertThat(owner.client()
                            .put("/api/v1/account/username", Map.of("username", renamed))
                            .status())
                    .isEqualTo(200);

            JsonNode card = list(saver.client(), "").json().path("items").get(0);
            assertThat(card.path("id").asString()).isEqualTo(recipe.toString());
            assertThat(card.path("name").asString()).isEqualTo("New name");
            assertThat(card.path("classification").asString()).isEqualTo("NON_VEG");
            assertThat(card.path("totalMinutes").asInt()).isEqualTo(45);
            assertThat(card.path("creatorUsername").asString()).isEqualTo(renamed);
        }
    }

    @ParameterizedTest
    @CsvSource({"size=0,size,OUT_OF_RANGE", "size=51,size,OUT_OF_RANGE", "cursor=nonsense,cursor,INVALID"})
    void refusesInvalidParameters(String query, String field, String code) {
        try (User saver = newUser(port, jdbc, "Saver")) {
            Response response = list(saver.client(), "?" + query);

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            JsonNode error = response.json().path("errors").get(0);
            assertThat(error.path("field").asString()).isEqualTo(field);
            assertThat(error.path("code").asString()).isEqualTo(code);
        }
    }
}
