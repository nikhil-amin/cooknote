package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Every state-changing endpoint of contracts/accounts-api.md and contracts/submissions-api.md rejects a missing or wrong CSRF token
 * with 403 CSRF_TOKEN_INVALID and changes nothing (FR-026, SC-010).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class CsrfIT {

    private static final String PASSWORD = "simmering-tomatoes-42";
    private static final String OTHER_PASSWORD = "roasted-peppers-and-garlic";

    private record Endpoint(String method, String path, Map<String, String> body) {}

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private String username;
    private String newcomer;

    @BeforeEach
    void createAccount() {
        username = ApiClient.uniqueUsername("Guarded");
        newcomer = ApiClient.uniqueUsername("Newcomer");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
            assertThat(client.logout().status()).isEqualTo(204);
        }
    }

    private List<Endpoint> stateChangingEndpoints(UUID submission, UUID recipe, UUID othersRecipe, UUID savedRecipe) {
        return List.of(
                new Endpoint(
                        "POST",
                        "/api/v1/accounts",
                        Map.of("username", newcomer, "password", PASSWORD, "passwordConfirmation", PASSWORD)),
                new Endpoint("POST", "/api/v1/session", Map.of("username", username, "password", PASSWORD)),
                new Endpoint("DELETE", "/api/v1/session", Map.of()),
                new Endpoint("PUT", "/api/v1/account/username", Map.of("username", newcomer)),
                new Endpoint(
                        "PUT",
                        "/api/v1/account/password",
                        Map.of(
                                "currentPassword",
                                PASSWORD,
                                "newPassword",
                                OTHER_PASSWORD,
                                "newPasswordConfirmation",
                                OTHER_PASSWORD)),
                new Endpoint("POST", "/api/v1/account/deletion", Map.of("password", PASSWORD)),
                new Endpoint(
                        "POST",
                        "/api/v1/submissions",
                        Map.of("title", "Guarded", "ingredients", "salt", "method", "Boil.")),
                new Endpoint("POST", "/api/v1/submissions/" + submission + "/retry", Map.of()),
                new Endpoint("PUT", "/api/v1/submissions/" + submission, Map.of("title", "Guarded")),
                new Endpoint("DELETE", "/api/v1/submissions/" + submission, Map.of()),
                new Endpoint("PUT", "/api/v1/recipes/" + recipe, Map.of("name", "Guarded")),
                new Endpoint("DELETE", "/api/v1/recipes/" + recipe, Map.of()),
                new Endpoint("PUT", "/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", "PUBLIC")),
                new Endpoint("PUT", "/api/v1/bookmarks/" + othersRecipe, Map.of()),
                new Endpoint("DELETE", "/api/v1/bookmarks/" + savedRecipe, Map.of()));
    }

    @Test
    void missingTokenIsRejectedAndChangesNothing() {
        assertEveryEndpointRejects(
                (client, endpoint) -> client.sendWithoutCsrf(endpoint.method(), endpoint.path(), endpoint.body()));
    }

    @Test
    void wrongTokenIsRejectedAndChangesNothing() {
        assertEveryEndpointRejects((client, endpoint) -> client.sendWithCsrf(
                endpoint.method(),
                endpoint.path(),
                endpoint.body(),
                UUID.randomUUID().toString()));
    }

    private void assertEveryEndpointRejects(BiFunction<ApiClient, Endpoint, Response> send) {
        try (ApiClient client = new ApiClient(port);
                RecipeTestSupport.User other = RecipeTestSupport.newUser(port, jdbc, "Publisher")) {
            assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
            UUID id = idOf(username);
            String hash = hashOf(id);
            int sessions = sessionCount(id);
            UUID submission = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE);
            UUID recipe = RecipeTestSupport.insertRecipe(jdbc, id, "Guarded");
            String recipeState = RecipeTestSupport.snapshot(jdbc, recipe);
            String submissionState = submissionState(id);
            UUID unsaved = RecipeTestSupport.insertPublicRecipe(jdbc, other.id(), "Not saved", "VEG", Instant.now());
            UUID saved = RecipeTestSupport.insertPublicRecipe(jdbc, other.id(), "Saved", "VEG", Instant.now());
            assertThat(client.put("/api/v1/bookmarks/" + saved, null).status()).isEqualTo(200);
            String sessionCookie = client.sessionCookie().orElseThrow();

            for (Endpoint endpoint : stateChangingEndpoints(submission, recipe, unsaved, saved)) {
                Response response = send.apply(client, endpoint);

                assertThat(response.status())
                        .as("%s %s", endpoint.method(), endpoint.path())
                        .isEqualTo(403);
                assertThat(response.code())
                        .as("%s %s", endpoint.method(), endpoint.path())
                        .isEqualTo("CSRF_TOKEN_INVALID");
            }

            assertThat(idOf(username)).isEqualTo(id);
            assertThat(hashOf(id)).isEqualTo(hash);
            assertThat(sessionCount(id)).isEqualTo(sessions);
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM user_account WHERE lower(username) = lower(?)",
                            Integer.class,
                            newcomer))
                    .isZero();
            assertThat(submissionState(id)).isEqualTo(submissionState);
            assertThat(RecipeTestSupport.snapshot(jdbc, recipe)).isEqualTo(recipeState);
            assertThat(jdbc.queryForList("SELECT recipe_id FROM bookmark WHERE user_id = ?", UUID.class, id))
                    .containsExactly(saved);
            assertThat(client.sessionCookie()).contains(sessionCookie);
            assertThat(client.get("/api/v1/account").json().path("username").asString())
                    .isEqualTo(username);
        }
    }

    private UUID idOf(String name) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, name);
    }

    /** Every submission of the owner with its status, retries and attempts, plus the owner's recipe count. */
    private String submissionState(UUID owner) {
        return jdbc.queryForList(
                        "SELECT s.id, s.status, s.retry_count, s.attempt_count,"
                                + " (SELECT count(*) FROM recipe r WHERE r.owner_id = s.owner_id) AS recipes"
                                + " FROM submission s WHERE s.owner_id = ? ORDER BY s.id",
                        owner)
                .toString();
    }

    private String hashOf(UUID id) {
        return jdbc.queryForObject("SELECT password_hash FROM user_account WHERE id = ?", String.class, id);
    }

    private int sessionCount(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM spring_session WHERE principal_name = ?", Integer.class, id.toString());
    }
}
