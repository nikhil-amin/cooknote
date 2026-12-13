package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** My Recipes: ordering, search, filter and paging (FR-001–FR-006, SC-003). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class RecipeListIT {

    private static final Instant BASE = Instant.parse("2026-01-01T00:00:00Z");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.nikhilamin.cooknote.photo.PhotoStorageProperties photoStorage;

    private record Seeded(UUID id, String name, String classification, Instant createdAt, Instant updatedAt) {}

    private Seeded seed(User user, String name, String classification, int createdDay, int updatedDay) {
        Instant created = BASE.plusSeconds(createdDay * 86_400L);
        Instant updated = BASE.plusSeconds(updatedDay * 86_400L);
        UUID id = insertRecipe(jdbc, user.id(), name, classification, 10, 20, created, updated);
        return new Seeded(id, name, classification, created, updated);
    }

    private static Response list(User user, String query) {
        return user.client().get("/api/v1/recipes" + query);
    }

    private static List<String> ids(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.path("items").forEach(item -> ids.add(item.path("id").asString()));
        return ids;
    }

    private static List<String> names(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.path("items").forEach(item -> names.add(item.path("name").asString()));
        return names;
    }

    /** Every ID over all pages, checking {@code hasMore} on the way. */
    private static List<String> allPages(User user, String query, int size) {
        List<String> all = new ArrayList<>();
        for (int page = 0; page < 100; page++) {
            Response response = list(user, "?size=" + size + "&page=" + page + query);
            assertThat(response.status()).as(response.body()).isEqualTo(200);
            all.addAll(ids(response.json()));
            if (!response.json().path("hasMore").asBoolean()) {
                return all;
            }
            assertThat(ids(response.json())).hasSize(size);
        }
        throw new AssertionError("hasMore never became false");
    }

    /** 005 FR-007: each card says whether the recipe is Public or Private. */
    @Test
    void summariesCarryVisibility() {
        try (User user = newUser(port, jdbc, "Labels")) {
            Seeded shared = seed(user, "Shared", "VEG", 1, 2);
            seed(user, "Hidden", "VEG", 1, 1);
            RecipeTestSupport.setVisibility(jdbc, shared.id(), "PUBLIC", BASE);

            JsonNode items = list(user, "").json().path("items");

            assertThat(items.get(0).path("visibility").asString()).isEqualTo("PUBLIC");
            assertThat(items.get(1).path("visibility").asString()).isEqualTo("PRIVATE");
        }
    }

    @Test
    void aNewUserHasAnEmptyList() {
        try (User user = newUser(port, jdbc, "Empty")) {
            Response response = list(user, "");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.json().path("items").size()).isZero();
            assertThat(response.json().path("page").asInt()).isZero();
            assertThat(response.json().path("size").asInt()).isEqualTo(20);
            assertThat(response.json().path("hasMore").asBoolean()).isFalse();
        }
    }

    @Test
    void listsOnlyMyRecipesMostRecentlyUpdatedFirst() {
        try (User user = newUser(port, jdbc, "Mine");
                User other = newUser(port, jdbc, "Theirs")) {
            seed(user, "Old", "VEG", 1, 1);
            seed(user, "Edited", "NON_VEG", 2, 9);
            seed(user, "New", "VEG", 3, 3);
            seed(other, "Foreign", "VEG", 4, 4);

            JsonNode page = list(user, "").json();

            assertThat(names(page)).containsExactly("Edited", "New", "Old");
            JsonNode card = page.path("items").get(0);
            assertThat(card.path("classification").asString()).isEqualTo("NON_VEG");
            assertThat(card.path("totalMinutes").asInt()).isEqualTo(30);
            assertThat(Instant.parse(card.path("updatedAt").asString())).isEqualTo(BASE.plusSeconds(9 * 86_400L));
            assertThat(card.has("ingredients")).isFalse();
        }
    }

    /** 008 FR-011: cards carry the photo member; order and paging are unchanged by photos. */
    @Test
    void cardsCarryThePhotoMemberAndPagingIsUnchanged() {
        try (User user = newUser(port, jdbc, "PhotoCards")) {
            List<String> expected = new ArrayList<>();
            java.util.Map<String, UUID> photos = new java.util.HashMap<>();
            for (int i = 5; i >= 1; i--) {
                Seeded seeded = seed(user, "Recipe", "VEG", i, i);
                expected.add(seeded.id().toString());
                if (i % 2 == 0) {
                    photos.put(
                            seeded.id().toString(),
                            com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto(
                                    jdbc, photoStorage, user.id(), seeded.id()));
                }
            }

            assertThat(allPages(user, "", 2)).containsExactlyElementsOf(expected);
            list(user, "")
                    .json()
                    .path("items")
                    .forEach(item -> com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                            item, photos.get(item.path("id").asString())));
        }
    }

    @Test
    void pagingReturnsEveryRecipeOnce() {
        try (User user = newUser(port, jdbc, "Pager")) {
            List<String> expected = new ArrayList<>();
            for (int i = 5; i >= 1; i--) {
                expected.add(seed(user, "Recipe", "VEG", i, i).id().toString());
            }

            assertThat(allPages(user, "", 2)).containsExactlyElementsOf(expected);
        }
    }

    @ParameterizedTest(name = "{0} → {1} {2}")
    @CsvSource({
        "page=-1, page, OUT_OF_RANGE",
        "size=0, size, OUT_OF_RANGE",
        "size=51, size, OUT_OF_RANGE",
        "sort=rating, sort, INVALID",
        "classification=VEGAN, classification, INVALID",
        "q=a%00b, q, INVALID"
    })
    void invalidParametersAreRefused(String query, String field, String code) {
        try (User user = newUser(port, jdbc, "BadQuery")) {
            Response response = list(user, "?" + query);

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(response.json().path("errors").get(0).path("field").asString())
                    .isEqualTo(field);
            assertThat(response.json().path("errors").get(0).path("code").asString())
                    .isEqualTo(code);
        }
    }

    @Test
    void searchTextOverTwoHundredCharactersIsRefused() {
        try (User user = newUser(port, jdbc, "LongQuery")) {
            Response response = list(user, "?q=" + "a".repeat(201));

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.json().path("errors").get(0).path("code").asString())
                    .isEqualTo("TOO_LONG");
        }
    }

    @Test
    void searchMatchesPartOfTheNameIgnoringCaseAndCombinesWithTheFilter() {
        try (User user = newUser(port, jdbc, "Search")) {
            seed(user, "Paneer Butter Masala", "VEG", 1, 3);
            seed(user, "Butter Chicken", "NON_VEG", 2, 2);
            seed(user, "Dal Tadka", "VEG", 3, 1);

            assertThat(names(list(user, "?q=BUTTER").json())).containsExactly("Paneer Butter Masala", "Butter Chicken");
            assertThat(names(list(user, "?q=%20butter%20&classification=VEG").json()))
                    .containsExactly("Paneer Butter Masala");
            assertThat(names(list(user, "?classification=VEG").json()))
                    .containsExactly("Paneer Butter Masala", "Dal Tadka");
            assertThat(names(list(user, "?classification=NON_VEG").json())).containsExactly("Butter Chicken");
            assertThat(names(list(user, "?q=biryani").json())).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {"%; 100% Millet", "_; snake_case Soup", "\\; back\\slash Stew"})
    void patternCharactersMatchThemselves(String term, String expected) {
        try (User user = newUser(port, jdbc, "Literal")) {
            seed(user, "100% Millet", "VEG", 1, 1);
            seed(user, "snake_case Soup", "VEG", 2, 2);
            seed(user, "back\\slash Stew", "VEG", 3, 3);
            seed(user, "Plain Rice", "VEG", 4, 4);

            JsonNode page = list(user, "?q=" + URLEncoder.encode(term, StandardCharsets.UTF_8))
                    .json();

            assertThat(names(page)).containsExactly(expected);
        }
    }

    /** SC-003: every filter × sort × search pages through every match exactly once, in order. */
    @Test
    void everyCombinationPagesThroughEveryMatchInOrder() {
        try (User user = newUser(port, jdbc, "Matrix")) {
            // Letters only, so Java and the database agree on name order. Many ties on purpose.
            List<String> pool = List.of("aloo", "Aloo", "butterdal", "Butterpaneer", "chana", "dosa");
            List<Seeded> all = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                all.add(seed(user, pool.get(i % pool.size()), i % 3 == 0 ? "NON_VEG" : "VEG", i / 4, 20 - i / 5));
            }
            Comparator<Seeded> byId = Comparator.comparing(r -> r.id().toString());
            Comparator<Seeded> byCreated = Comparator.comparing(Seeded::createdAt);
            Comparator<Seeded> byUpdated = Comparator.comparing(Seeded::updatedAt);
            Comparator<Seeded> byName = Comparator.comparing(r -> r.name().toLowerCase(Locale.ROOT));

            for (RecipeSort sort : RecipeSort.values()) {
                Comparator<Seeded> order = switch (sort) {
                    case UPDATED -> byUpdated.thenComparing(byId).reversed();
                    case NEWEST -> byCreated.thenComparing(byId).reversed();
                    case OLDEST -> byCreated.thenComparing(byId);
                    case NAME -> byName.thenComparing(byCreated).thenComparing(byId);
                };
                for (String classification : new String[] {null, "VEG", "NON_VEG"}) {
                    for (String q : new String[] {null, "butter"}) {
                        List<String> expected = all.stream()
                                .filter(r -> classification == null
                                        || r.classification().equals(classification))
                                .filter(r -> q == null
                                        || r.name().toLowerCase(Locale.ROOT).contains(q))
                                .sorted(order)
                                .map(r -> r.id().toString())
                                .toList();
                        String query = "&sort=" + sort.apiValue()
                                + (classification == null ? "" : "&classification=" + classification)
                                + (q == null ? "" : "&q=" + q);

                        assertThat(allPages(user, query, 7)).as(query).containsExactlyElementsOf(expected);
                    }
                }
            }
        }
    }
}
