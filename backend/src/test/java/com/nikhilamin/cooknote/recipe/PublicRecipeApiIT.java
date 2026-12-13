package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.anonymous;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertPublicRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** The public recipe view, open to everyone (005 FR-008–FR-010; contracts/public-recipes-api.md). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class PublicRecipeApiIT {

    private static final Instant PUBLISHED = Instant.parse("2026-12-01T10:00:00Z");

    /** Everything a public recipe shows, and nothing else (FR-009, SC-006). */
    private static final String[] MEMBERS = {
        "id",
        "name",
        "classification",
        "ingredients",
        "steps",
        "prepMinutes",
        "cookMinutes",
        "totalMinutes",
        "servings",
        "creatorUsername",
        "publishedAt",
        "photo"
    };

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.nikhilamin.cooknote.photo.PhotoStorageProperties photoStorage;

    private static String path(Object id) {
        return "/api/v1/public/recipes/" + id;
    }

    private String usernameOf(UUID id) {
        return jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, id);
    }

    @Test
    void aVisitorSeesTheWholeRecipeAndNothingPrivate() {
        try (User owner = newUser(port, jdbc, "Chef");
                ApiClient visitor = anonymous(port)) {
            UUID id = insertPublicRecipe(jdbc, owner.id(), "Paneer Butter Masala", "VEG", PUBLISHED);

            Response response = visitor.get(path(id));

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.setCookies())
                    .noneSatisfy(cookie -> assertThat(cookie).startsWith(ApiClient.SESSION_COOKIE + "="));
            JsonNode recipe = response.json();
            assertThat(recipe.propertyNames()).containsExactlyInAnyOrder(MEMBERS);
            assertThat(recipe.path("id").asString()).isEqualTo(id.toString());
            assertThat(recipe.path("name").asString()).isEqualTo("Paneer Butter Masala");
            assertThat(recipe.path("classification").asString()).isEqualTo("VEG");
            assertThat(recipe.path("ingredients").get(0).path("name").asString())
                    .isEqualTo("paneer");
            assertThat(recipe.path("ingredients").get(0).path("quantity").asString())
                    .isEqualTo("200");
            assertThat(recipe.path("ingredients").get(1).path("name").asString())
                    .isEqualTo("salt");
            assertThat(recipe.path("ingredients").get(1).path("unit").isNull()).isTrue();
            assertThat(recipe.path("steps").get(0).asString()).isEqualTo("Heat the butter.");
            assertThat(recipe.path("steps").get(1).asString()).isEqualTo("Add the paneer.");
            assertThat(recipe.path("prepMinutes").asInt()).isEqualTo(10);
            assertThat(recipe.path("cookMinutes").asInt()).isEqualTo(20);
            assertThat(recipe.path("totalMinutes").asInt()).isEqualTo(30);
            assertThat(recipe.path("servings").asString()).isEqualTo("Serves 4");
            assertThat(recipe.path("creatorUsername").asString()).isEqualTo(usernameOf(owner.id()));
            assertThat(Instant.parse(recipe.path("publishedAt").asString())).isEqualTo(PUBLISHED);
        }
    }

    /** 008 FR-012: the public view carries the photo member, null without a photo. */
    @Test
    void thePublicViewCarriesThePhotoMember() {
        try (User owner = newUser(port, jdbc, "PhotoChef");
                ApiClient visitor = anonymous(port)) {
            UUID without = insertPublicRecipe(jdbc, owner.id(), "Plain dal", "VEG", PUBLISHED);
            UUID with = insertPublicRecipe(jdbc, owner.id(), "Pictured dal", "VEG", PUBLISHED);
            UUID photo =
                    com.nikhilamin.cooknote.photo.PhotoTestSupport.insertPhoto(jdbc, photoStorage, owner.id(), with);

            com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                    visitor.get(path(without)).json(), null);
            com.nikhilamin.cooknote.photo.PhotoTestSupport.assertPhotoMember(
                    visitor.get(path(with)).json(), photo);
        }
    }

    /** FR-010, research R9: the same answer for every caller, so nothing reveals the recipe exists. */
    @Test
    void privateUnknownAndMalformedRecipesAreNotFoundForEveryone() {
        try (User owner = newUser(port, jdbc, "Keeper");
                User other = newUser(port, jdbc, "Curious");
                ApiClient visitor = anonymous(port)) {
            UUID hidden = insertRecipe(jdbc, owner.id(), "Family secret");

            for (ApiClient caller : List.of(visitor, other.client(), owner.client())) {
                for (Object id : new Object[] {hidden, UUID.randomUUID(), "not-a-recipe"}) {
                    Response response = caller.get(path(id));

                    assertThat(response.status()).as("%s", id).isEqualTo(404);
                    assertThat(response.code()).isEqualTo("RECIPE_NOT_FOUND");
                    assertThat(response.json().path("detail").asString()).isEqualTo("This recipe could not be found.");
                    assertThat(response.body()).doesNotContain("Family secret");
                }
            }
        }
    }

    @Test
    void theOwnerGetsTheSamePublicShapeFromThisEndpoint() {
        try (User owner = newUser(port, jdbc, "Mirror")) {
            UUID id = insertPublicRecipe(jdbc, owner.id(), "Dal", "VEG", PUBLISHED);

            JsonNode recipe = owner.client().get(path(id)).json();

            assertThat(recipe.propertyNames()).containsExactlyInAnyOrder(MEMBERS);
        }
    }

    private static void makePrivate(User owner, UUID id) {
        assertThat(owner.client()
                        .put("/api/v1/recipes/" + id + "/visibility", Map.of("visibility", "PRIVATE"))
                        .status())
                .isEqualTo(200);
    }

    private static List<String> exploreIds(Response page) {
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        List<String> ids = new ArrayList<>();
        page.json().path("items").forEach(item -> ids.add(item.path("id").asString()));
        return ids;
    }

    /** FR-006: once make-private has answered, nobody else can read the recipe. */
    @Test
    void aRecipeMadePrivateIsGoneForEveryoneElseAtOnce() {
        try (User owner = newUser(port, jdbc, "Retract");
                User other = newUser(port, jdbc, "Watcher");
                ApiClient visitor = anonymous(port)) {
            // Newer than anything else, so these lead Explore.
            UUID newer = insertPublicRecipe(jdbc, owner.id(), "Newer", "VEG", Instant.parse("2031-01-02T00:00:00Z"));
            UUID id = insertPublicRecipe(jdbc, owner.id(), "Retracted", "VEG", Instant.parse("2031-01-01T00:00:00Z"));
            Response first = visitor.get("/api/v1/public/recipes?size=1");
            assertThat(exploreIds(first)).containsExactly(newer.toString());
            String cursor = first.json().path("nextCursor").asString();
            assertThat(exploreIds(visitor.get("/api/v1/public/recipes?size=1&cursor=" + cursor)))
                    .containsExactly(id.toString());

            makePrivate(owner, id);

            for (ApiClient caller : List.of(visitor, other.client())) {
                assertThat(caller.get(path(id)).status()).isEqualTo(404);
                assertThat(exploreIds(caller.get("/api/v1/public/recipes"))).doesNotContain(id.toString());
                assertThat(exploreIds(caller.get("/api/v1/public/recipes?q=retracted")))
                        .doesNotContain(id.toString());
                assertThat(exploreIds(caller.get("/api/v1/public/recipes?cursor=" + cursor)))
                        .doesNotContain(id.toString());
            }
        }
    }

    private record Read(long startedAt, int status) {}

    /** SC-005: readers running while the recipe is made private never see it afterwards. */
    @Test
    void noReadStartedAfterMakePrivateSeesTheRecipe() throws Exception {
        try (User owner = newUser(port, jdbc, "Parallel");
                ApiClient first = anonymous(port);
                ApiClient second = anonymous(port);
                ExecutorService threads = Executors.newFixedThreadPool(2)) {
            for (int run = 0; run < 20; run++) {
                UUID id = insertPublicRecipe(jdbc, owner.id(), "Run " + run, "VEG", PUBLISHED);
                AtomicBoolean stop = new AtomicBoolean();
                CountDownLatch reading = new CountDownLatch(2);
                List<Future<List<Read>>> readers = new ArrayList<>();
                for (ApiClient client : List.of(first, second)) {
                    readers.add(threads.submit(() -> {
                        List<Read> reads = new ArrayList<>();
                        boolean last = false;
                        while (!last) {
                            // One more read after being told to stop, which is after the answer.
                            last = stop.get();
                            long startedAt = System.nanoTime();
                            reads.add(new Read(startedAt, client.get(path(id)).status()));
                            reading.countDown();
                        }
                        return reads;
                    }));
                }
                reading.await();

                makePrivate(owner, id);
                long answeredAt = System.nanoTime();
                stop.set(true);

                for (Future<List<Read>> reader : readers) {
                    List<Read> after = reader.get().stream()
                            .filter(read -> read.startedAt() > answeredAt)
                            .toList();
                    assertThat(after)
                            .isNotEmpty()
                            .allSatisfy(read -> assertThat(read.status()).isEqualTo(404));
                }
            }
        }
    }

    /** FR-PRF-04: the creator's current username is shown. */
    @Test
    void aUsernameChangeShowsInThePublicView() {
        try (User owner = newUser(port, jdbc, "Before");
                ApiClient visitor = anonymous(port)) {
            UUID id = insertPublicRecipe(jdbc, owner.id(), "Dal", "VEG", PUBLISHED);
            String renamed = ApiClient.uniqueUsername("After");

            assertThat(owner.client()
                            .put("/api/v1/account/username", Map.of("username", renamed))
                            .status())
                    .isEqualTo(200);

            assertThat(visitor.get(path(id)).json().path("creatorUsername").asString())
                    .isEqualTo(renamed);
        }
    }
}
