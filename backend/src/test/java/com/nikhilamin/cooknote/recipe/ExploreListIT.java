package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.setVisibility;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Explore: order, paging, search and filter (005 FR-012–FR-018, SC-004). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class ExploreListIT {

    private static final Instant BASE = Instant.parse("2026-06-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.nikhilamin.cooknote.photo.PhotoStorageProperties photoStorage;

    /** Explore shows everyone's recipes, so each test starts with none public. */
    @BeforeEach
    void nothingIsPublic() {
        jdbc.update("UPDATE recipe SET visibility = 'PRIVATE', published_at = NULL WHERE visibility = 'PUBLIC'");
    }

    private UUID publish(User owner, String name, String classification, int minute) {
        return insertPublicRecipe(jdbc, owner.id(), name, classification, BASE.plusSeconds(minute * 60L));
    }

    private static Response explore(ApiClient client, String query) {
        return client.get("/api/v1/public/recipes" + query);
    }

    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    /** Every ID over all pages, following {@code nextCursor} until it is null. */
    private static List<UUID> allPages(ApiClient client, String filter, int size) {
        List<UUID> all = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < 100; page++) {
            Response response = explore(client, "?size=" + size + filter + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(response.status()).as(response.body()).isEqualTo(200);
            all.addAll(ids(response.json()));
            JsonNode next = response.json().path("nextCursor");
            if (next.isNull()) {
                return all;
            }
            assertThat(ids(response.json())).hasSize(size);
            cursor = next.asString();
        }
        throw new AssertionError("nextCursor never became null");
    }

    /** The expected order: newest published first, then by ID. */
    private List<UUID> publicIdsInOrder() {
        return jdbc.queryForList(
                "SELECT id FROM recipe WHERE visibility = 'PUBLIC' ORDER BY published_at DESC, id DESC", UUID.class);
    }

    @Test
    void anEmptyExploreHasNoItemsAndNoNextPage() {
        try (ApiClient visitor = anonymous(port)) {
            Response response = explore(visitor, "");

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.setCookies())
                    .noneSatisfy(cookie -> assertThat(cookie).startsWith(ApiClient.SESSION_COOKIE + "="));
            assertThat(response.json().path("items").size()).isZero();
            assertThat(response.json().has("nextCursor")).isTrue();
            assertThat(response.json().path("nextCursor").isNull()).isTrue();
        }
    }

    /** 006 research R7: the codec moved to the shared package; Explore pages as before. */
    @Test
    void theCursorFromTheFirstPageFetchesTheSecond() {
        try (User owner = newUser(port, jdbc, "Paged");
                ApiClient visitor = anonymous(port)) {
            UUID older = publish(owner, "Older", "VEG", 1);
            UUID newer = publish(owner, "Newer", "VEG", 2);
            JsonNode first = explore(visitor, "?size=1").json();
            assertThat(ids(first)).containsExactly(newer);

            JsonNode second = explore(
                            visitor,
                            "?size=1&cursor=" + first.path("nextCursor").asString())
                    .json();

            assertThat(ids(second)).containsExactly(older);
            assertThat(second.path("nextCursor").isNull()).isTrue();
        }
    }

    @Test
    void pagesThroughEveryPublicRecipeOnceNewestPublishedFirst() {
        try (User first = newUser(port, jdbc, "One");
                User second = newUser(port, jdbc, "Two");
                User third = newUser(port, jdbc, "Three");
                ApiClient visitor = anonymous(port)) {
            List<UUID> published = new ArrayList<>();
            List<UUID> hidden = new ArrayList<>();
            int n = 0;
            for (User user : List.of(first, second, third)) {
                for (int i = 0; i < 8; i++) {
                    // Minutes repeat across users, so several recipes share a published time.
                    published.add(publish(user, "Dish " + n++, "VEG", i / 2));
                }
                hidden.add(insertRecipe(jdbc, user.id(), "Hidden " + n++));
            }

            List<UUID> seen = allPages(visitor, "", 7);

            assertThat(seen)
                    .containsExactlyElementsOf(publicIdsInOrder())
                    .containsExactlyInAnyOrderElementsOf(published)
                    .doesNotContainAnyElementsOf(hidden);
            // A signed-in caller sees the same, their own recipes included.
            assertThat(allPages(first.client(), "", 7)).isEqualTo(seen);
        }
    }

    /** 008 FR-011: cards carry the photo member; order and paging are unchanged by photos. */
    @Test
    void cardsCarryThePhotoMemberAndPagingIsUnchanged() {
        try (User owner = newUser(port, jdbc, "PhotoExplore");
                ApiClient visitor = anonymous(port)) {
            java.util.Map<UUID, UUID> photos = new java.util.HashMap<>();
            for (int n = 0; n < 6; n++) {
                UUID recipe = publish(owner, "Dish " + n, "VEG", n / 2);
                if (n % 2 == 0) {
                    photos.put(
                            recipe,
                            com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto(
                                    jdbc, photoStorage, owner.id(), recipe));
                }
            }

            assertThat(allPages(visitor, "", 4)).containsExactlyElementsOf(publicIdsInOrder());
            explore(visitor, "")
                    .json()
                    .path("items")
                    .forEach(item -> com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                            item, photos.get(UUID.fromString(item.path("id").asString()))));
        }
    }

    @Test
    void cardsCarryOnlyTheDocumentedFields() {
        try (User user = newUser(port, jdbc, "Fields");
                ApiClient visitor = anonymous(port)) {
            UUID id = publish(user, "Paneer", "VEG", 1);
            UUID untimed = insertRecipe(jdbc, user.id(), "Chicken", "NON_VEG", 10, null, BASE, BASE);
            setVisibility(jdbc, untimed, "PUBLIC", BASE);
            String username =
                    jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, user.id());

            JsonNode items = explore(visitor, "").json().path("items");

            JsonNode card = items.get(0);
            assertThat(card.propertyNames())
                    .containsExactlyInAnyOrder(
                            "id", "name", "classification", "totalMinutes", "creatorUsername", "photo");
            assertThat(card.path("id").asString()).isEqualTo(id.toString());
            assertThat(card.path("name").asString()).isEqualTo("Paneer");
            assertThat(card.path("classification").asString()).isEqualTo("VEG");
            assertThat(card.path("totalMinutes").asInt()).isEqualTo(30);
            assertThat(card.path("creatorUsername").asString()).isEqualTo(username);
            assertThat(items.get(1).path("totalMinutes").isNull()).isTrue();
            assertThat(items.get(1).path("classification").asString()).isEqualTo("NON_VEG");
        }
    }

    /** US2 scenario 4: changes between pages never repeat or skip a recipe that stays public. */
    @Test
    void recipesPublishedOrHiddenWhilePagingDoNotDisturbTheRest() {
        try (User user = newUser(port, jdbc, "Churn");
                ApiClient visitor = anonymous(port)) {
            List<UUID> newestFirst = new ArrayList<>();
            for (int i = 12; i >= 1; i--) {
                newestFirst.add(publish(user, "Dish " + i, "VEG", i));
            }
            JsonNode firstPage = explore(visitor, "?size=5").json();
            assertThat(ids(firstPage)).containsExactlyElementsOf(newestFirst.subList(0, 5));

            publish(user, "Just published", "VEG", 100);
            UUID alreadySeen = newestFirst.get(1);
            UUID notYetSeen = newestFirst.get(8);
            setVisibility(jdbc, alreadySeen, "PRIVATE", null);
            setVisibility(jdbc, notYetSeen, "PRIVATE", null);

            List<UUID> rest = new ArrayList<>();
            String cursor = firstPage.path("nextCursor").asString();
            while (cursor != null) {
                JsonNode page = explore(visitor, "?size=5&cursor=" + cursor).json();
                rest.addAll(ids(page));
                cursor = page.path("nextCursor").isNull()
                        ? null
                        : page.path("nextCursor").asString();
            }

            List<UUID> expected = new ArrayList<>(newestFirst.subList(5, 12));
            expected.remove(notYetSeen);
            assertThat(rest).containsExactlyElementsOf(expected);
        }
    }

    private static String q(String text) {
        return "q=" + URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    private static List<String> names(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.path("items").forEach(item -> names.add(item.path("name").asString()));
        return names;
    }

    /** Spec US4: search by part of a name, filter by classification; private recipes never match. */
    @Test
    void findsPublicRecipesByNameAndClassification() {
        try (User user = newUser(port, jdbc, "Searcher");
                ApiClient visitor = anonymous(port)) {
            publish(user, "Paneer Butter Masala", "VEG", 3);
            publish(user, "Butter Chicken", "NON_VEG", 2);
            publish(user, "Dal Tadka", "VEG", 1);
            insertRecipe(jdbc, user.id(), "Butter Naan");

            assertThat(names(explore(visitor, "?q=BUTTER").json()))
                    .containsExactly("Paneer Butter Masala", "Butter Chicken");
            assertThat(names(explore(visitor, "?classification=VEG").json()))
                    .containsExactly("Paneer Butter Masala", "Dal Tadka");
            assertThat(names(explore(visitor, "?classification=NON_VEG").json()))
                    .containsExactly("Butter Chicken");
            assertThat(names(explore(visitor, "").json()))
                    .containsExactly("Paneer Butter Masala", "Butter Chicken", "Dal Tadka");
            assertThat(names(explore(visitor, "?q=butter&classification=VEG").json()))
                    .containsExactly("Paneer Butter Masala");
            assertThat(names(explore(visitor, "?q=biryani").json())).isEmpty();
            assertThat(names(explore(visitor, "?q=%20%20").json())).hasSize(3);
        }
    }

    /** SC-004: every filter, with and without a search, pages to each match exactly once. */
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({"ALL,     false", "ALL,     true", "VEG,     false", "VEG,     true", "NON_VEG, false", "NON_VEG, true"
    })
    void pagesThroughEveryMatchOnce(String classification, boolean searching) {
        try (User user = newUser(port, jdbc, "Matrix");
                ApiClient visitor = anonymous(port)) {
            for (int i = 0; i < 60; i++) {
                publish(user, (i % 2 == 0 ? "Butter dish " : "Dal ") + i, i % 3 == 0 ? "NON_VEG" : "VEG", i / 3);
            }
            insertRecipe(jdbc, user.id(), "Butter secret");
            StringBuilder filter = new StringBuilder();
            StringBuilder condition = new StringBuilder();
            if (!classification.equals("ALL")) {
                filter.append("&classification=").append(classification);
                condition
                        .append(" AND classification = '")
                        .append(classification)
                        .append('\'');
            }
            if (searching) {
                filter.append("&q=butter");
                condition.append(" AND lower(name) LIKE '%butter%'");
            }

            List<UUID> expected = jdbc.queryForList(
                    "SELECT id FROM recipe WHERE visibility = 'PUBLIC'" + condition
                            + " ORDER BY published_at DESC, id DESC",
                    UUID.class);

            assertThat(expected).hasSizeGreaterThan(7);
            assertThat(allPages(visitor, filter.toString(), 7)).containsExactlyElementsOf(expected);
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
            delimiter = '|',
            value = {"100%    | 100% Cocoa", "e_c     | Snake_case soup", "k\\s    | Back\\slash stew"})
    void wildcardCharactersMatchOnlyThemselves(String search, String only) {
        try (User user = newUser(port, jdbc, "Literal");
                ApiClient visitor = anonymous(port)) {
            int minute = 0;
            for (String name : List.of(
                    "100% Cocoa",
                    "100 Cocoa", "Snake_case soup", "Snake case soup", "Back\\slash stew", "Backslash stew")) {
                publish(user, name, "VEG", minute++);
            }

            assertThat(names(explore(visitor, "?" + q(search)).json())).containsExactly(only);
        }
    }

    @Test
    void badSearchAndClassificationAreRefused() {
        try (ApiClient visitor = anonymous(port)) {
            assertRefused(explore(visitor, "?q=" + "x".repeat(201)), "q", "TOO_LONG");
            assertRefused(explore(visitor, "?q=%00"), "q", "INVALID");
            assertRefused(explore(visitor, "?classification=VEGAN"), "classification", "INVALID");
        }
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "cursor=nonsense, cursor, INVALID",
        "cursor=, cursor, INVALID",
        "size=0, size, OUT_OF_RANGE",
        "size=51, size, OUT_OF_RANGE"
    })
    void badParametersAreRefused(String query, String field, String code) {
        try (ApiClient visitor = anonymous(port)) {
            assertRefused(explore(visitor, "?" + query), field, code);
        }
    }

    private static void assertRefused(Response response, String field, String code) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        JsonNode error = response.json().path("errors").get(0);
        assertThat(error.path("field").asString()).isEqualTo(field);
        assertThat(error.path("code").asString()).isEqualTo(code);
    }
}
