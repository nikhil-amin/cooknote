package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Spec US5 scenarios 1–5, FR-016, FR-023, SC-009. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, AccountDeletionIT.DeletedEvents.class})
class AccountDeletionIT {

    /** Every {@link AccountDeleted} seen, and whether a transaction was active when it was published. */
    @org.springframework.boot.test.context.TestConfiguration
    static class DeletedEvents {

        final java.util.List<String> seen = new java.util.concurrent.CopyOnWriteArrayList<>();

        @org.springframework.context.event.EventListener
        void on(AccountDeleted deleted) {
            seen.add(deleted.userId() + " "
                    + org.springframework.transaction.support.TransactionSynchronizationManager
                            .isActualTransactionActive());
        }
    }

    @Autowired
    private DeletedEvents deletedEvents;

    private static final String PASSWORD = "simmering-tomatoes-42";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @MockitoSpyBean
    private AccountSessions accountSessions;

    private String username;

    @BeforeEach
    void createAccount() {
        username = ApiClient.uniqueUsername("Leaver");
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
            assertThat(client.logout().status()).isEqualTo(204);
        }
    }

    @Test
    void deletionRemovesTheAccountAndEverySession() {
        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            UUID id = idOf(username);
            assertThat(sessionCount(id)).isEqualTo(2);

            Response response = delete(deviceA, PASSWORD);

            assertThat(response.status()).isEqualTo(204);
            assertThat(response.setCookies())
                    .anySatisfy(cookie -> assertThat(cookie)
                            .startsWith(ApiClient.SESSION_COOKIE + "=")
                            .containsIgnoringCase("Max-Age=0"));
            assertThat(deviceA.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(401);
            assertThat(accountCount(id)).isZero();
            assertThat(sessionCount(id)).isZero();
        }

        try (ApiClient client = new ApiClient(port)) {
            Response login = client.login(username, PASSWORD);
            assertThat(login.status()).isEqualTo(401);
            assertThat(login.code()).isEqualTo("INVALID_CREDENTIALS");
        }
        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, PASSWORD).status()).isEqualTo(201);
        }
    }

    /** SC-009, FR-029: submissions, attempts and recipes go with the account, in the same transaction. */
    @Test
    void deletionRemovesEverySubmissionAttemptAndRecipe() {
        worker.runOnce();
        try (ApiClient client = signedIn();
                ApiClient other = SubmissionTestSupport.newUser(port, "Bystander")) {
            UUID id = idOf(username);
            UUID saved = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE);
            UUID ready = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE);
            UUID failed = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE + "\n#fake:provider-error");
            UUID othersSubmission = SubmissionTestSupport.submit(other, SubmissionTestSupport.RECIPE);
            worker.runOnce();
            assertThat(client.post("/api/v1/submissions/" + saved + "/recipe", SubmissionTestSupport.saveBody("Kept"))
                            .status())
                    .isEqualTo(201);
            UUID othersRecipe = UUID.fromString(other.post(
                            "/api/v1/submissions/" + othersSubmission + "/recipe",
                            SubmissionTestSupport.saveBody("Theirs"))
                    .json()
                    .path("recipeId")
                    .asString());
            UUID pending = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE);
            UUID inFlight = SubmissionTestSupport.submit(client, SubmissionTestSupport.RECIPE);
            List<Claimed> claimed = worker.claim(10);
            assertThat(claimed).extracting(Claimed::id).contains(pending, inFlight);
            assertThat(ownedRows(id)).allSatisfy(count -> assertThat(count).isPositive());

            assertThat(delete(client, PASSWORD).status()).isEqualTo(204);

            assertThat(ownedRows(id)).containsOnly(0);
            assertThat(SubmissionTestSupport.status(jdbc, othersSubmission)).isEqualTo("SAVED");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM recipe_step WHERE recipe_id = ?", Integer.class, othersRecipe))
                    .isPositive();
            assertThat(List.of(ready, failed))
                    .allSatisfy(gone -> assertThat(jdbc.queryForObject(
                                    "SELECT count(*) FROM submission WHERE id = ?", Integer.class, gone))
                            .isZero());

            // The in-flight analysis finishes after the deletion: discarded without error.
            claimed.forEach(worker::processClaimed);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM submission WHERE id = ?", Integer.class, inFlight))
                    .isZero();
        }
    }

    /** 005 FR-009: a deleted account's public recipes leave Explore and their links stop working. */
    @Test
    void deletionRemovesPublicRecipesFromExploreAndTheirLinks() {
        String marker = "Dq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (ApiClient client = signedIn();
                ApiClient visitor = RecipeTestSupport.anonymous(port)) {
            UUID recipe =
                    RecipeTestSupport.insertPublicRecipe(jdbc, idOf(username), "Soup " + marker, "VEG", Instant.now());
            String link = "/api/v1/public/recipes/" + recipe;
            String search = "/api/v1/public/recipes?q=" + marker;
            assertThat(visitor.get(link).status()).isEqualTo(200);
            assertThat(visitor.get(search).json().path("items").size()).isEqualTo(1);

            assertThat(delete(client, PASSWORD).status()).isEqualTo(204);

            assertThat(visitor.get(link).status()).isEqualTo(404);
            Response explore = visitor.get(search);
            assertThat(explore.status()).isEqualTo(200);
            assertThat(explore.json().path("items").size()).isZero();
        }
    }

    /** 006 FR-013: the account's own bookmarks go, and so do others' bookmarks to its recipes. */
    @Test
    void deletionRemovesBookmarksInBothDirections() {
        try (ApiClient client = signedIn();
                RecipeTestSupport.User other = RecipeTestSupport.newUser(port, jdbc, "Bystander")) {
            UUID id = idOf(username);
            UUID mine = RecipeTestSupport.insertPublicRecipe(jdbc, id, "Mine", "VEG", Instant.now());
            UUID theirs = RecipeTestSupport.insertPublicRecipe(jdbc, other.id(), "Theirs", "VEG", Instant.now());
            assertThat(client.put("/api/v1/bookmarks/" + theirs, null).status()).isEqualTo(200);
            assertThat(other.client().put("/api/v1/bookmarks/" + mine, null).status())
                    .isEqualTo(200);

            assertThat(delete(client, PASSWORD).status()).isEqualTo(204);

            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM bookmark WHERE user_id IN (?, ?) OR recipe_id IN (?, ?)",
                            Integer.class,
                            id,
                            other.id(),
                            mine,
                            theirs))
                    .isZero();
            assertThat(other.client().get("/api/v1/recipes/" + theirs).status()).isEqualTo(200);
        }
    }

    /** 007 FR-012, SC-004: the profile is gone, and looks like one that never existed. */
    @Test
    void deletionRemovesThePublicProfile() {
        try (ApiClient client = signedIn();
                ApiClient visitor = RecipeTestSupport.anonymous(port)) {
            RecipeTestSupport.insertPublicRecipe(jdbc, idOf(username), "Soup", "VEG", Instant.now());
            String profile = "/api/v1/public/profiles/" + username;
            String never = "/api/v1/public/profiles/" + ApiClient.uniqueUsername("Never");
            assertThat(visitor.get(profile).status()).isEqualTo(200);

            assertThat(delete(client, PASSWORD).status()).isEqualTo(204);

            for (String suffix : List.of("", "/recipes")) {
                Response gone = visitor.get(profile + suffix);
                Response unknown = visitor.get(never + suffix);
                assertThat(gone.status()).isEqualTo(404);
                assertThat(unknown.status()).isEqualTo(404);
                assertThat(gone.code()).isEqualTo("PROFILE_NOT_FOUND");
                assertThat(gone.json().propertyNames())
                        .containsExactlyInAnyOrderElementsOf(unknown.json().propertyNames());
                for (String member : List.of("status", "code", "title", "detail")) {
                    assertThat(gone.json().path(member))
                            .isEqualTo(unknown.json().path(member));
                }
            }
        }
    }

    private List<Integer> ownedRows(UUID owner) {
        return List.of(
                jdbc.queryForObject("SELECT count(*) FROM submission WHERE owner_id = ?", Integer.class, owner),
                jdbc.queryForObject(
                        "SELECT count(*) FROM analysis_attempt a JOIN submission s ON s.id = a.submission_id"
                                + " WHERE s.owner_id = ?",
                        Integer.class,
                        owner),
                jdbc.queryForObject("SELECT count(*) FROM recipe WHERE owner_id = ?", Integer.class, owner),
                jdbc.queryForObject(
                        "SELECT count(*) FROM recipe_ingredient i JOIN recipe r ON r.id = i.recipe_id WHERE r.owner_id = ?",
                        Integer.class,
                        owner),
                jdbc.queryForObject(
                        "SELECT count(*) FROM recipe_step t JOIN recipe r ON r.id = t.recipe_id WHERE r.owner_id = ?",
                        Integer.class,
                        owner));
    }

    /** 008 FR-017: photo files of the account are removed after this event's transaction commits. */
    @Test
    void accountDeletedIsPublishedOnceInsideTheDeletion() {
        try (ApiClient client = signedIn()) {
            UUID id = idOf(username);

            assertThat(delete(client, "not-the-password").status()).isEqualTo(400);
            assertThat(deletedEvents.seen).noneMatch(entry -> entry.startsWith(id.toString()));

            assertThat(delete(client, PASSWORD).status()).isEqualTo(204);
            assertThat(deletedEvents.seen.stream().filter(entry -> entry.startsWith(id.toString())))
                    .containsExactly(id + " true");
        }
    }

    @Test
    void wrongPasswordChangesNothing() {
        try (ApiClient client = signedIn()) {
            UUID id = idOf(username);

            Response response = delete(client, "not-the-password");

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("CURRENT_PASSWORD_INCORRECT");
            assertThat(accountCount(id)).isEqualTo(1);
            assertThat(client.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void missingPasswordIsAFieldError() {
        try (ApiClient client = signedIn()) {
            Response response = client.post("/api/v1/account/deletion", Map.of());

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        }
    }

    @Test
    void aFailureAfterTheSessionDeleteRollsBackEverything() {
        doAnswer(invocation -> {
                    invocation.callRealMethod();
                    throw new RuntimeException("simulated failure after deleting sessions");
                })
                .when(accountSessions)
                .deleteAll(any());

        try (ApiClient deviceA = signedIn();
                ApiClient deviceB = signedIn()) {
            UUID id = idOf(username);
            int sessionsBefore = sessionCount(id);

            Response response = delete(deviceA, PASSWORD);

            assertThat(response.status()).isEqualTo(500);
            assertThat(accountCount(id)).isEqualTo(1);
            assertThat(sessionCount(id)).isEqualTo(sessionsBefore);
            assertThat(deviceB.get("/api/v1/account").status()).isEqualTo(200);
        }
    }

    @Test
    void requiresSignIn() {
        try (ApiClient client = new ApiClient(port)) {
            assertThat(delete(client, PASSWORD).status()).isEqualTo(401);
        }
    }

    private ApiClient signedIn() {
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
        return client;
    }

    private static Response delete(ApiClient client, String password) {
        return client.post("/api/v1/account/deletion", Map.of("password", password));
    }

    private UUID idOf(String name) {
        return jdbc.queryForObject("SELECT id FROM user_account WHERE username = ?", UUID.class, name);
    }

    private int accountCount(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM user_account WHERE id = ?", Integer.class, id);
    }

    private int sessionCount(UUID id) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM spring_session WHERE principal_name = ?", Integer.class, id.toString());
    }
}
