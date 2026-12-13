package com.nikhilamin.cooknote.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Helpers for recipe integration tests: users and recipes seeded directly in the database. */
public final class RecipeTestSupport {

    public static final String PASSWORD = "simmering-tomatoes-42";

    private RecipeTestSupport() {}

    /** A signed-in account and its internal ID. */
    public record User(ApiClient client, UUID id) implements AutoCloseable {
        @Override
        public void close() {
            client.close();
        }
    }

    public static User newUser(int port, JdbcTemplate jdbc, String prefix) {
        ApiClient client = new ApiClient(port);
        String username = ApiClient.uniqueUsername(prefix);
        assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
        UUID id = jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, username);
        return new User(client, id);
    }

    /** A second signed-in client for the same account. */
    public static ApiClient anotherClient(int port, JdbcTemplate jdbc, UUID userId) {
        String username = jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, userId);
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
        return client;
    }

    public static UUID insertRecipe(JdbcTemplate jdbc, UUID owner, String name) {
        Instant now = Instant.now();
        return insertRecipe(jdbc, owner, name, "VEG", 10, 20, now, now);
    }

    /**
     * A recipe with two ingredients and two steps, plus the SAVED submission it came from and that
     * submission's one analysis attempt.
     */
    public static UUID insertRecipe(
            JdbcTemplate jdbc,
            UUID owner,
            String name,
            String classification,
            Integer prepMinutes,
            Integer cookMinutes,
            Instant createdAt,
            Instant updatedAt) {
        UUID submission = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO submission (id, owner_id, title, ingredients_text, method_text, planned_recipe_id,
                                        status, created_at, status_changed_at, next_attempt_trigger, attempt_count)
                VALUES (?, ?, 'Onions', '1 onion', 'Chop onions.', ?, 'SAVED', ?, ?, 'SUBMISSION', 1)
                """, submission, owner, id, Timestamp.from(createdAt), Timestamp.from(createdAt));
        jdbc.update("""
                INSERT INTO analysis_attempt (submission_id, attempt_no, trigger, started_at, finished_at, outcome)
                VALUES (?, 1, 'SUBMISSION', now(), now(), 'SUCCEEDED')
                """, submission);
        jdbc.update(
                """
                INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, prep_minutes,
                                    cook_minutes, servings, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'Serves 4', ?, ?)
                """,
                id,
                owner,
                submission,
                name,
                classification,
                prepMinutes,
                cookMinutes,
                Timestamp.from(createdAt),
                Timestamp.from(updatedAt));
        jdbc.update("INSERT INTO recipe_ingredient VALUES (?, 0, 'paneer', '200', 'g')", id);
        jdbc.update("INSERT INTO recipe_ingredient VALUES (?, 1, 'salt', NULL, NULL)", id);
        jdbc.update("INSERT INTO recipe_step VALUES (?, 0, 'Heat the butter.')", id);
        jdbc.update("INSERT INTO recipe_step VALUES (?, 1, 'Add the paneer.')", id);
        return id;
    }

    /** Sets visibility directly; {@code publishedAt} must be null exactly when Private. */
    public static void setVisibility(JdbcTemplate jdbc, UUID recipeId, String visibility, Instant publishedAt) {
        jdbc.update(
                "UPDATE recipe SET visibility = ?, published_at = ? WHERE id = ?",
                visibility,
                publishedAt == null ? null : Timestamp.from(publishedAt),
                recipeId);
    }

    /** A recipe published at the given time. */
    public static UUID insertPublicRecipe(
            JdbcTemplate jdbc, UUID owner, String name, String classification, Instant publishedAt) {
        UUID id = insertRecipe(jdbc, owner, name, classification, 10, 20, publishedAt, publishedAt);
        setVisibility(jdbc, id, "PUBLIC", publishedAt);
        return id;
    }

    /**
     * Many recipes in one statement, each with one ingredient, one step and its source submission.
     * Recipe {@code n} (from 1) is named {@code namePattern} with "{n}" replaced by its number, and
     * a public one is published {@code n} seconds after {@code publishedFrom}.
     */
    public static void seedRecipes(
            JdbcTemplate jdbc,
            UUID owner,
            int count,
            String visibility,
            Instant publishedFrom,
            String classification,
            String namePattern) {
        jdbc.update(
                """
                WITH ids AS (
                    SELECT gen_random_uuid() AS submission_id, gen_random_uuid() AS recipe_id, n
                      FROM generate_series(1, ?) AS n
                ), submissions AS (
                    INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                            status_changed_at, next_attempt_trigger)
                    SELECT submission_id, ?, 'Chop onions.', recipe_id, 'SAVED', now(), now(), 'SUBMISSION' FROM ids
                ), recipes AS (
                    INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, prep_minutes,
                                        cook_minutes, created_at, updated_at, visibility, published_at)
                    SELECT recipe_id, ?, submission_id, replace(?, '{n}', n::text), ?, 10, 20, now(), now(), ?,
                           CASE WHEN ? = 'PUBLIC' THEN ?::timestamptz + make_interval(secs => n) END
                      FROM ids
                ), ingredients AS (
                    INSERT INTO recipe_ingredient (recipe_id, position, name) SELECT recipe_id, 0, 'salt' FROM ids
                )
                INSERT INTO recipe_step (recipe_id, position, text) SELECT recipe_id, 0, 'Cook.' FROM ids
                """,
                count,
                owner,
                owner,
                namePattern,
                classification,
                visibility,
                visibility,
                Timestamp.from(publishedFrom));
    }

    /** A visitor: no session and no CSRF token. */
    public static ApiClient anonymous(int port) {
        return new ApiClient(port);
    }

    public static UUID sourceSubmission(JdbcTemplate jdbc, UUID recipeId) {
        return jdbc.queryForObject("SELECT source_submission_id FROM recipe WHERE id = ?", UUID.class, recipeId);
    }

    /** Everything stored for a recipe, for "nothing changed" assertions. */
    public static String snapshot(JdbcTemplate jdbc, UUID recipeId) {
        return jdbc.queryForList("SELECT * FROM recipe WHERE id = ?", recipeId).toString()
                + jdbc.queryForList("SELECT * FROM recipe_ingredient WHERE recipe_id = ? ORDER BY position", recipeId)
                + jdbc.queryForList("SELECT * FROM recipe_step WHERE recipe_id = ? ORDER BY position", recipeId);
    }

    /** A valid edit body. */
    public static String editBody(String name, long version) {
        return """
                {"name": "%s", "classification": "NON_VEG",
                 "ingredients": [{"name": "chicken", "quantity": "500", "unit": "g"}],
                 "steps": ["Marinate.", "Cook."],
                 "prepMinutes": 15, "cookMinutes": 30, "servings": "Serves 2", "version": %d}
                """.formatted(name, version);
    }
}
