package com.nikhilamin.cooknote.recipe;

import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.editBody;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.insertRecipe;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.newUser;
import static com.nikhilamin.cooknote.recipe.RecipeTestSupport.snapshot;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport.User;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** SC-007: another user's recipe, an unknown ID and a malformed ID all look the same. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class RecipeOwnershipIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private static List<String> unreachable(UUID foreign) {
        return List.of(foreign.toString(), UUID.randomUUID().toString(), "not-a-uuid", "1-1-1-1-1");
    }

    private static void assertNotFound(Response response, String id) {
        assertThat(response.status()).as(id + " " + response.body()).isEqualTo(404);
        assertThat(response.code()).as(id).isEqualTo("RECIPE_NOT_FOUND");
    }

    @Test
    void readingSomeoneElsesRecipeIsNotFound() {
        try (User owner = newUser(port, jdbc, "Owner");
                User intruder = newUser(port, jdbc, "Intruder")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Secret");

            for (String id : unreachable(recipe)) {
                assertNotFound(intruder.client().get("/api/v1/recipes/" + id), id);
            }
            assertThat(intruder.client()
                            .get("/api/v1/recipes")
                            .json()
                            .path("items")
                            .size())
                    .isZero();
        }
    }

    @Test
    void editingSomeoneElsesRecipeIsNotFoundAndChangesNothing() {
        try (User owner = newUser(port, jdbc, "Owner");
                User intruder = newUser(port, jdbc, "Intruder")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Secret");
            String before = snapshot(jdbc, recipe);

            for (String id : unreachable(recipe)) {
                assertNotFound(intruder.client().put("/api/v1/recipes/" + id, editBody("Mine now", 0)), id);
            }
            assertThat(snapshot(jdbc, recipe)).isEqualTo(before);
        }
    }

    @Test
    void deletingSomeoneElsesRecipeIsNotFoundAndDeletesNothing() {
        try (User owner = newUser(port, jdbc, "Owner");
                User intruder = newUser(port, jdbc, "Intruder")) {
            UUID recipe = insertRecipe(jdbc, owner.id(), "Secret");
            UUID submission = RecipeTestSupport.sourceSubmission(jdbc, recipe);
            String before = snapshot(jdbc, recipe);

            for (String id : unreachable(recipe)) {
                assertNotFound(intruder.client().delete("/api/v1/recipes/" + id), id);
            }
            assertThat(snapshot(jdbc, recipe)).isEqualTo(before);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM submission WHERE id = ?", Integer.class, submission))
                    .isEqualTo(1);
        }
    }

    /** 006 FR-BMK-04, FR-015: saving a recipe gives no rights over it. */
    @Test
    void savingARecipeGivesNoOwnerAccess() {
        try (User owner = newUser(port, jdbc, "Owner");
                User saver = newUser(port, jdbc, "Saver")) {
            UUID recipe = RecipeTestSupport.insertPublicRecipe(jdbc, owner.id(), "Shared", "VEG", Instant.now());
            assertThat(saver.client().put("/api/v1/bookmarks/" + recipe, null).status())
                    .isEqualTo(200);
            String before = snapshot(jdbc, recipe);
            String path = "/api/v1/recipes/" + recipe;

            assertNotFound(saver.client().get(path), path);
            assertNotFound(saver.client().put(path, editBody("Mine now", 0)), path);
            assertNotFound(
                    saver.client().put(path + "/visibility", Map.of("visibility", "PRIVATE")), path + "/visibility");
            assertNotFound(saver.client().delete(path), path);
            assertThat(snapshot(jdbc, recipe)).isEqualTo(before);
        }
    }
}
