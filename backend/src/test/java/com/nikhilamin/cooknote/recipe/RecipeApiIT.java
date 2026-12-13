package com.nikhilamin.cooknote.recipe;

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
import com.nikhilamin.cooknote.photo.PhotoStorageProperties;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Recipe details and editing (FR-007–FR-012; contracts/recipes-api.md). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class RecipeApiIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PhotoStorageProperties photoStorage;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private static Response put(User user, UUID id, String body) {
        return user.client().put("/api/v1/recipes/" + id, body);
    }

    @Test
    void detailsReturnEveryValueInSavedOrder() {
        try (User user = newUser(port, jdbc, "Reader")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer Butter Masala");

            Response response = user.client().get("/api/v1/recipes/" + id);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            JsonNode recipe = response.json();
            assertThat(recipe.path("id").asString()).isEqualTo(id.toString());
            assertThat(recipe.path("name").asString()).isEqualTo("Paneer Butter Masala");
            assertThat(recipe.path("classification").asString()).isEqualTo("VEG");
            assertThat(recipe.path("ingredients").size()).isEqualTo(2);
            assertThat(recipe.path("ingredients").get(0).path("name").asString())
                    .isEqualTo("paneer");
            assertThat(recipe.path("ingredients").get(0).path("quantity").asString())
                    .isEqualTo("200");
            assertThat(recipe.path("ingredients").get(0).path("unit").asString())
                    .isEqualTo("g");
            assertThat(recipe.path("ingredients").get(1).path("name").asString())
                    .isEqualTo("salt");
            assertThat(recipe.path("ingredients").get(1).path("quantity").isNull())
                    .isTrue();
            assertThat(recipe.path("steps").get(0).asString()).isEqualTo("Heat the butter.");
            assertThat(recipe.path("steps").get(1).asString()).isEqualTo("Add the paneer.");
            assertThat(recipe.path("prepMinutes").asInt()).isEqualTo(10);
            assertThat(recipe.path("cookMinutes").asInt()).isEqualTo(20);
            assertThat(recipe.path("totalMinutes").asInt()).isEqualTo(30);
            assertThat(recipe.path("servings").asString()).isEqualTo("Serves 4");
            assertThat(Instant.parse(recipe.path("createdAt").asString())).isNotNull();
            assertThat(Instant.parse(recipe.path("updatedAt").asString())).isNotNull();
            assertThat(recipe.path("version").asLong()).isZero();
        }
    }

    @ParameterizedTest(name = "prep {0}, cook {1}")
    @CsvSource(
            nullValues = "null",
            value = {"0, 20, 20", "10, null, null", "null, 20, null", "null, null, null"})
    void totalTimeIsOnlyGivenWhenBothAreSet(Integer prep, Integer cook, Integer total) {
        try (User user = newUser(port, jdbc, "Timer")) {
            Instant now = Instant.now();
            UUID id = insertRecipe(jdbc, user.id(), "Dal", "VEG", prep, cook, now, now);

            JsonNode recipe = user.client().get("/api/v1/recipes/" + id).json();

            assertThat(recipe.has("totalMinutes")).isTrue();
            if (total == null) {
                assertThat(recipe.path("totalMinutes").isNull()).isTrue();
            } else {
                assertThat(recipe.path("totalMinutes").asInt()).isEqualTo(total);
            }
        }
    }

    /** 008 contracts/photos-api.md: the photo member is null without a photo and filled in with one. */
    @Test
    void detailsAndEditsCarryThePhotoMember() {
        try (User user = newUser(port, jdbc, "PhotoReader")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer Butter Masala");
            JsonNode before = user.client().get("/api/v1/recipes/" + id).json();
            assertThat(before.has("photo")).isTrue();
            assertThat(before.path("photo").isNull()).isTrue();

            UUID photo = PhotoTestSupport.insertPhoto(jdbc, photoStorage, user.id(), id);

            JsonNode after = user.client().get("/api/v1/recipes/" + id).json().path("photo");
            assertThat(after.path("thumbnailUrl").asString()).isEqualTo("/api/v1/photos/" + photo + "/thumbnail");
            assertThat(after.path("displayUrl").asString()).isEqualTo("/api/v1/photos/" + photo + "/display");
            assertThat(after.path("width").asInt()).isEqualTo(PhotoTestSupport.WIDTH);
            assertThat(after.path("height").asInt()).isEqualTo(PhotoTestSupport.HEIGHT);
            Response edited =
                    put(user, id, editBody("Edited", before.path("version").asLong()));
            assertThat(edited.status()).as(edited.body()).isEqualTo(200);
            assertThat(edited.json().path("photo").path("displayUrl").asString())
                    .isEqualTo("/api/v1/photos/" + photo + "/display");
        }
    }

    @Test
    void requiresASession() {
        try (ApiClient anonymous = new ApiClient(port)) {
            assertThat(anonymous.get("/api/v1/recipes").status()).isEqualTo(401);
            assertThat(anonymous.get("/api/v1/recipes/" + UUID.randomUUID()).status())
                    .isEqualTo(401);
        }
    }

    @Test
    void editReplacesTheRecipeAndBumpsTheVersion() {
        try (User user = newUser(port, jdbc, "Editor")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            UUID source = RecipeTestSupport.sourceSubmission(jdbc, id);
            JsonNode before = user.client().get("/api/v1/recipes/" + id).json();
            clock.advance(Duration.ofHours(1));

            Response response = put(user, id, editBody("Chicken curry", 0));

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            JsonNode after = response.json();
            assertThat(after.path("name").asString()).isEqualTo("Chicken curry");
            assertThat(after.path("classification").asString()).isEqualTo("NON_VEG");
            assertThat(after.path("ingredients").size()).isEqualTo(1);
            assertThat(after.path("steps").get(0).asString()).isEqualTo("Marinate.");
            assertThat(after.path("totalMinutes").asInt()).isEqualTo(45);
            assertThat(after.path("version").asLong()).isEqualTo(1);
            assertThat(after.path("createdAt").asString())
                    .isEqualTo(before.path("createdAt").asString());
            assertThat(Instant.parse(after.path("updatedAt").asString()))
                    .isAfter(Instant.parse(before.path("updatedAt").asString()).plusSeconds(3000));
            assertThat(user.client().get("/api/v1/recipes/" + id).json()).isEqualTo(after);
            assertThat(RecipeTestSupport.sourceSubmission(jdbc, id)).isEqualTo(source);
        }
    }

    @Test
    void listsCanGrowShrinkAndReorderAndOptionalValuesCanBeCleared() {
        try (User user = newUser(port, jdbc, "Reorder")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            String grown = """
                    {"name": "  Paneer  ", "classification": "VEG",
                     "ingredients": [{"name": " salt ", "quantity": "", "unit": "  "},
                                     {"name": "paneer", "quantity": " 250 ", "unit": "g"},
                                     {"name": "butter"}],
                     "steps": ["  Add the paneer. ", "Heat the butter.", "Serve."],
                     "prepMinutes": null, "cookMinutes": null, "servings": " ", "version": 0}
                    """;

            Response response = put(user, id, grown);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            JsonNode recipe = response.json();
            assertThat(recipe.path("name").asString()).isEqualTo("Paneer");
            assertThat(recipe.path("ingredients").size()).isEqualTo(3);
            assertThat(recipe.path("ingredients").get(0).path("name").asString())
                    .isEqualTo("salt");
            assertThat(recipe.path("ingredients").get(0).path("quantity").isNull())
                    .isTrue();
            assertThat(recipe.path("ingredients").get(0).path("unit").isNull()).isTrue();
            assertThat(recipe.path("ingredients").get(1).path("quantity").asString())
                    .isEqualTo("250");
            assertThat(recipe.path("steps").size()).isEqualTo(3);
            assertThat(recipe.path("steps").get(0).asString()).isEqualTo("Add the paneer.");
            assertThat(recipe.path("prepMinutes").isNull()).isTrue();
            assertThat(recipe.path("cookMinutes").isNull()).isTrue();
            assertThat(recipe.path("totalMinutes").isNull()).isTrue();
            assertThat(recipe.path("servings").isNull()).isTrue();

            Response shrunk = put(user, id, editBody("Paneer", 1));

            assertThat(shrunk.status()).as(shrunk.body()).isEqualTo(200);
            assertThat(shrunk.json().path("ingredients").size()).isEqualTo(1);
            assertThat(shrunk.json().path("steps").size()).isEqualTo(2);
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM recipe_ingredient WHERE recipe_id = ?", Integer.class, id))
                    .isEqualTo(1);
        }
    }

    static Stream<Arguments> invalidBodies() {
        String ok = editBody("Curry", 0);
        return Stream.of(
                Arguments.of(ok.replace("\"Curry\"", "\"  \""), "name", "REQUIRED"),
                Arguments.of(ok.replace("\"Curry\"", "\"" + "x".repeat(201) + "\""), "name", "TOO_LONG"),
                Arguments.of(ok.replace("\"NON_VEG\"", "\"VEGAN\""), "classification", "INVALID"),
                Arguments.of(
                        ok.replace("[{\"name\": \"chicken\", \"quantity\": \"500\", \"unit\": \"g\"}]", "[]"),
                        "ingredients",
                        "TOO_FEW"),
                Arguments.of(ok.replace("\"chicken\"", "\"\""), "ingredients[0].name", "REQUIRED"),
                Arguments.of(ok.replace("[\"Marinate.\", \"Cook.\"]", "[]"), "steps", "TOO_FEW"),
                Arguments.of(ok.replace("\"Cook.\"", "\" \""), "steps[1]", "REQUIRED"),
                Arguments.of(ok.replace("\"prepMinutes\": 15", "\"prepMinutes\": -1"), "prepMinutes", "OUT_OF_RANGE"),
                Arguments.of(ok.replace("\"prepMinutes\": 15", "\"prepMinutes\": 1.5"), "prepMinutes", "INVALID"),
                Arguments.of(
                        ok.replace("\"cookMinutes\": 30", "\"cookMinutes\": 10081"), "cookMinutes", "OUT_OF_RANGE"),
                Arguments.of(ok.replace("\"Serves 2\"", "\"" + "x".repeat(101) + "\""), "servings", "TOO_LONG"),
                Arguments.of(ok.replace(", \"version\": 0", ""), "version", "REQUIRED"));
    }

    @ParameterizedTest(name = "{1} {2}")
    @MethodSource("invalidBodies")
    void invalidEditsAreRefusedAndNothingChanges(String body, String field, String code) {
        try (User user = newUser(port, jdbc, "BadEdit")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            String before = snapshot(jdbc, id);

            Response response = put(user, id, body);

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            boolean found = false;
            for (JsonNode error : response.json().path("errors")) {
                found |= error.path("field").asString().equals(field)
                        && error.path("code").asString().equals(code);
            }
            assertThat(found).as("%s %s in %s", field, code, response.body()).isTrue();
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
        }
    }

    /** 005 FR-001: a saved recipe starts Private. */
    @Test
    void detailsShowThatARecipeIsPrivateByDefault() {
        try (User user = newUser(port, jdbc, "Quiet")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");

            JsonNode recipe = user.client().get("/api/v1/recipes/" + id).json();

            assertThat(recipe.path("visibility").asString()).isEqualTo("PRIVATE");
            assertThat(recipe.has("publishedAt")).isTrue();
            assertThat(recipe.path("publishedAt").isNull()).isTrue();
        }
    }

    /** 005 FR-004: an edit never changes visibility or the published time (research R3). */
    @ParameterizedTest(name = "body names visibility: {0}")
    @ValueSource(booleans = {false, true})
    void editingAPublicRecipeKeepsItsVisibilityAndPublishedTime(boolean bodyNamesVisibility) {
        try (User user = newUser(port, jdbc, "PublicEdit")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            Instant published = Instant.parse("2026-12-01T10:00:00.123456Z");
            RecipeTestSupport.setVisibility(jdbc, id, "PUBLIC", published);
            String body = editBody("Chicken curry", 0);
            if (bodyNamesVisibility) {
                body = body.replace(
                        "\"version\": 0", "\"visibility\": \"PRIVATE\", \"publishedAt\": null, \"version\": 0");
            }

            Response response = put(user, id, body);

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            JsonNode after = user.client().get("/api/v1/recipes/" + id).json();
            assertThat(after.path("name").asString()).isEqualTo("Chicken curry");
            assertThat(after.path("visibility").asString()).isEqualTo("PUBLIC");
            assertThat(Instant.parse(after.path("publishedAt").asString())).isEqualTo(published);
        }
    }

    @Test
    void aStaleVersionIsAConflictEvenWhenFieldsAreAlsoInvalid() {
        try (User user = newUser(port, jdbc, "Stale")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            assertThat(put(user, id, editBody("First", 0)).status()).isEqualTo(200);
            String before = snapshot(jdbc, id);

            Response stale = put(user, id, editBody("Second", 0));
            Response staleAndInvalid = put(user, id, editBody(" ", 0));

            assertThat(stale.status()).as(stale.body()).isEqualTo(409);
            assertThat(stale.code()).isEqualTo("RECIPE_VERSION_CONFLICT");
            assertThat(staleAndInvalid.code()).isEqualTo("RECIPE_VERSION_CONFLICT");
            assertThat(snapshot(jdbc, id)).isEqualTo(before);
        }
    }

    @Test
    void editingADeletedRecipeIsNotFound() {
        try (User user = newUser(port, jdbc, "Gone")) {
            UUID id = insertRecipe(jdbc, user.id(), "Paneer");
            jdbc.update("DELETE FROM recipe WHERE id = ?", id);

            Response response = put(user, id, editBody("Back", 0));

            assertThat(response.status()).isEqualTo(404);
            assertThat(response.code()).isEqualTo("RECIPE_NOT_FOUND");
        }
    }
}
