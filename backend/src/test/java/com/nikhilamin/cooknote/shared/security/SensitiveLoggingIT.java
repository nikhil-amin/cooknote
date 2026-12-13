package com.nikhilamin.cooknote.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

/**
 * Runs every account action with known unique values and checks that no secret reaches the log,
 * while the security events do (FR-027, SC-007).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(properties = "cooknote.analysis.timeout=1s")
@ExtendWith(OutputCaptureExtension.class)
class SensitiveLoggingIT {

    @LocalServerPort
    private int port;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void secretsNeverReachTheLog(CapturedOutput output) {
        String marker = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "first-secret-" + marker;
        String newPassword = "second-secret-" + marker;
        String wrongPassword = "wrong-secret-" + marker;
        String typedInFailedLogin = "Nobody_" + marker;
        String username = ApiClient.uniqueUsername("Logged");
        String renamed = ApiClient.uniqueUsername("Renamed");
        Set<String> secrets = new LinkedHashSet<>(Set.of(password, newPassword, wrongPassword, typedInFailedLogin));

        try (ApiClient client = new ApiClient(port)) {
            assertThat(client.register(username, password).status()).isEqualTo(201);
            collectTokens(client, secrets);
            assertThat(client.logout().status()).isEqualTo(204);

            assertThat(client.login(typedInFailedLogin, wrongPassword).status()).isEqualTo(401);
            assertThat(client.login(username, wrongPassword).status()).isEqualTo(401);
            assertThat(client.login(username, password).status()).isEqualTo(200);
            collectTokens(client, secrets);

            assertThat(client.put("/api/v1/account/username", Map.of("username", renamed))
                            .status())
                    .isEqualTo(200);
            assertThat(client.put(
                                    "/api/v1/account/password",
                                    Map.of(
                                            "currentPassword",
                                            password,
                                            "newPassword",
                                            newPassword,
                                            "newPasswordConfirmation",
                                            newPassword))
                            .status())
                    .isEqualTo(204);
            collectTokens(client, secrets);

            assertThat(client.post("/api/v1/account/deletion", Map.of("password", wrongPassword))
                            .status())
                    .isEqualTo(400);
            assertThat(client.post("/api/v1/account/deletion", Map.of("password", newPassword))
                            .status())
                    .isEqualTo(204);
        }

        String log = output.getAll();
        for (String secret : secrets) {
            assertThat(log).as("log must not contain a secret").doesNotContain(secret);
        }
        assertThat(log)
                .contains("cooknote.security")
                .contains("event=REGISTER outcome=SUCCESS")
                .contains("event=LOGIN outcome=FAILURE")
                .contains("event=LOGIN outcome=SUCCESS")
                .contains("event=USERNAME_CHANGE outcome=SUCCESS")
                .contains("event=PASSWORD_CHANGE outcome=SUCCESS")
                .contains("event=ACCOUNT_DELETE outcome=REJECTED")
                .contains("event=ACCOUNT_DELETE outcome=SUCCESS");
    }

    /** SC-010, FR-028, 010 FR-021: no title, ingredients, method or recipe content reaches the log. */
    @Test
    void submissionContentNeverReachesTheLog(CapturedOutput output) {
        String marker = "Zq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String text = "Marker " + marker + " curry\n" + SubmissionTestSupport.RECIPE + " Garnish with " + marker + ".";
        List<String> modes = List.of(
                "empty",
                "malformed",
                "wrong-format",
                "missing-fields",
                "partial",
                "rule-violation",
                "provider-error",
                "rate-limited",
                "timeout");
        worker.runOnce();

        try (ApiClient client = SubmissionTestSupport.newUser(port, "Marker")) {
            UUID succeeded = SubmissionTestSupport.submit(client, marker + " title", marker + " flour", text);
            List<UUID> failed = new ArrayList<>();
            for (String mode : modes) {
                failed.add(SubmissionTestSupport.submit(
                        client, marker + " title", marker + " flour", text + "\n#fake:" + mode + "-once"));
            }
            worker.runOnce();
            assertThat(SubmissionTestSupport.status(jdbc, succeeded)).isEqualTo("SAVED");
            assertThat(failed)
                    .allSatisfy(id ->
                            assertThat(SubmissionTestSupport.status(jdbc, id)).isEqualTo("FAILED"));

            clock.advance(Duration.ofMinutes(2));
            UUID retried = failed.getFirst();
            assertThat(client.post("/api/v1/submissions/" + retried + "/retry", null)
                            .status())
                    .isEqualTo(202);
            worker.runOnce();
            assertThat(SubmissionTestSupport.status(jdbc, retried)).isEqualTo("SAVED");

            // Edit one failed entry and delete another.
            String edit = "{\"title\":\"" + marker + "\",\"ingredients\":\"" + marker + "\",\"method\":\"" + marker
                    + "\",\"version\":0}";
            assertThat(PhotoTestSupport.multipart(
                                    client,
                                    "PUT",
                                    "/api/v1/submissions/" + failed.get(1),
                                    PhotoTestSupport.Part.json("entry", edit))
                            .status())
                    .isEqualTo(200);
            assertThat(client.delete("/api/v1/submissions/" + failed.get(2)).status())
                    .isEqualTo(204);
            worker.runOnce();
        }

        assertThat(output.getAll())
                .doesNotContain(marker)
                .contains("cooknote.submission")
                .contains("ANALYSIS_SUCCEEDED")
                .contains("ANALYSIS_FAILED")
                .contains("RECIPE_CREATED")
                .contains("ENTRY_EDITED")
                .contains("ENTRY_DELETED");
    }

    /**
     * 009 FR-019, SC-008: what an administrator does puts no original text, failure detail, password
     * or session ID in the log, and no text in the audit log.
     */
    @Test
    void adminActionsLogAndAuditNoContent(CapturedOutput output) {
        String marker = "Aq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String text = "Marker " + marker + " curry\n" + SubmissionTestSupport.RECIPE + "\n#fake:provider-error";
        String newPassword = "changed-secret-" + marker;
        Set<String> secrets = new LinkedHashSet<>(Set.of(marker, newPassword, AdminTestSupport.PASSWORD, "Simulated"));
        UUID adminId;
        UUID submission;

        try (ApiClient owner = SubmissionTestSupport.newUser(port, "Watched");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Watcher")) {
            adminId = AdminTestSupport.accountId(jdbc, admin);
            collectTokens(admin, secrets);
            submission = SubmissionTestSupport.submit(owner, text);
            AdminTestSupport.analyse(jdbc, worker, submission);
            String path = "/api/v1/admin/submissions/" + submission;

            assertThat(admin.get("/api/v1/admin/dashboard").status()).isEqualTo(200);
            assertThat(admin.get("/api/v1/admin/submissions?status=FAILED").status())
                    .isEqualTo(200);
            assertThat(admin.get(path).status()).isEqualTo(200);
            assertThat(admin.post(path + "/retry", null).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, submission);
            assertThat(admin.put(
                                    "/api/v1/account/password",
                                    Map.of(
                                            "currentPassword", AdminTestSupport.PASSWORD,
                                            "newPassword", newPassword,
                                            "newPasswordConfirmation", newPassword))
                            .status())
                    .isEqualTo(204);
            collectTokens(admin, secrets);
            assertThat(admin.logout().status()).isEqualTo(204);
        }

        String log = output.getAll();
        for (String secret : secrets) {
            assertThat(log).as("log must not contain a secret").doesNotContain(secret);
        }
        assertThat(log).contains("ADMIN_RETRY_REQUESTED");
        String audit = String.join(
                "\n",
                jdbc.queryForList(
                        "SELECT row_to_json(a)::text FROM audit_entry a WHERE actor_id = ? OR target_id = ?",
                        String.class,
                        adminId,
                        submission));
        assertThat(audit).contains("RETRY_REQUESTED");
        for (String secret : secrets) {
            assertThat(audit)
                    .as("audit log must not contain content or secrets")
                    .doesNotContain(secret);
        }
    }

    /** SC-009, FR-019: recipe names, contents and search text never reach the log; events do. */
    @Test
    void recipeContentAndSearchTextNeverReachTheLog(CapturedOutput output) {
        String marker = "Rq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID recipe;
        try (RecipeTestSupport.User user = RecipeTestSupport.newUser(port, jdbc, "RecipeLog")) {
            recipe = RecipeTestSupport.insertRecipe(jdbc, user.id(), "Name " + marker);
            String path = "/api/v1/recipes/" + recipe;
            String edit = RecipeTestSupport.editBody("Edited " + marker, 0).replace("Marinate.", "Step " + marker);

            assertThat(user.client().get("/api/v1/recipes?q=" + marker).status())
                    .isEqualTo(200);
            assertThat(user.client().get("/api/v1/recipes?sort=bad&q=" + marker).status())
                    .isEqualTo(400);
            assertThat(user.client().get(path).status()).isEqualTo(200);
            assertThat(user.client().put(path, edit).status()).isEqualTo(200);
            assertThat(user.client().put(path, edit).status()).isEqualTo(409);
            assertThat(user.client()
                            .put(path, RecipeTestSupport.editBody(marker.repeat(20), 1))
                            .status())
                    .isEqualTo(400);
            assertThat(user.client().delete(path).status()).isEqualTo(204);
        }

        assertThat(output.getAll())
                .doesNotContain(marker)
                .contains("cooknote.recipe")
                .contains("event=RECIPE_UPDATED recipeId=" + recipe)
                .contains("event=RECIPE_UPDATE_CONFLICT recipeId=" + recipe)
                .contains("event=RECIPE_DELETED recipeId=" + recipe)
                .contains("event=SOURCE_SUBMISSION_DELETED submissionId=");
    }

    /** 005 SC-008, FR-023: publishing and Explore log IDs only, never names or search text. */
    @Test
    void publishedContentAndExploreSearchTextNeverReachTheLog(CapturedOutput output) {
        String marker = "Pq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID recipe;
        try (RecipeTestSupport.User user = RecipeTestSupport.newUser(port, jdbc, "PublishLog");
                ApiClient visitor = RecipeTestSupport.anonymous(port)) {
            recipe = RecipeTestSupport.insertRecipe(jdbc, user.id(), "Name " + marker);
            String visibility = "/api/v1/recipes/" + recipe + "/visibility";

            assertThat(user.client()
                            .put(visibility, Map.of("visibility", "PUBLIC"))
                            .status())
                    .isEqualTo(200);
            assertThat(user.client()
                            .put(visibility, Map.of("visibility", "PUBLIC"))
                            .status())
                    .isEqualTo(200);
            assertThat(visitor.get("/api/v1/public/recipes/" + recipe).status()).isEqualTo(200);
            assertThat(visitor.get("/api/v1/public/recipes?q=" + marker).status())
                    .isEqualTo(200);
            assertThat(visitor.get("/api/v1/public/recipes?cursor=bad&q=" + marker)
                            .status())
                    .isEqualTo(400);
            assertThat(user.client()
                            .put(visibility, Map.of("visibility", marker))
                            .status())
                    .isEqualTo(400);
            assertThat(user.client()
                            .put(visibility, Map.of("visibility", "PRIVATE"))
                            .status())
                    .isEqualTo(200);
        }

        assertThat(output.getAll())
                .doesNotContain(marker)
                .contains("event=RECIPE_PUBLISHED recipeId=" + recipe + " userId=")
                .contains("event=RECIPE_VISIBILITY_UNCHANGED recipeId=" + recipe + " userId=")
                .contains("event=RECIPE_MADE_PRIVATE recipeId=" + recipe + " userId=");
    }

    /** 006 SC-007, FR-017: saving, listing and removing bookmarks log IDs only. */
    @Test
    void savedRecipeContentNeverReachesTheLog(CapturedOutput output) {
        String marker = "Bq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID recipe;
        try (RecipeTestSupport.User owner = RecipeTestSupport.newUser(port, jdbc, "SavedLog");
                RecipeTestSupport.User saver = RecipeTestSupport.newUser(port, jdbc, "SaverLog")) {
            recipe = RecipeTestSupport.insertPublicRecipe(jdbc, owner.id(), "Name " + marker, "VEG", Instant.now());
            String bookmark = "/api/v1/bookmarks/" + recipe;

            assertThat(saver.client().put(bookmark, null).status()).isEqualTo(200);
            assertThat(saver.client().get(bookmark).status()).isEqualTo(200);
            assertThat(saver.client().get("/api/v1/bookmarks").body()).contains(marker);
            assertThat(saver.client().get("/api/v1/bookmarks?cursor=" + marker).status())
                    .isEqualTo(400);
            assertThat(owner.client().put(bookmark, null).status()).isEqualTo(409);
            assertThat(saver.client().delete(bookmark).status()).isEqualTo(204);
            assertThat(saver.client().put(bookmark, null).status()).isEqualTo(200);
            assertThat(owner.client()
                            .put("/api/v1/recipes/" + recipe + "/visibility", Map.of("visibility", "PRIVATE"))
                            .status())
                    .isEqualTo(200);
        }

        assertThat(output.getAll())
                .doesNotContain(marker)
                .contains("cooknote.bookmark")
                .contains("event=BOOKMARK_SAVED recipeId=" + recipe + " userId=")
                .contains("event=BOOKMARK_REMOVED recipeId=" + recipe + " userId=")
                .contains("event=BOOKMARKS_REMOVED_RECIPE_PRIVATE recipeId=" + recipe + " userId=");
    }

    /** 007 FR-017: reading a profile logs no recipe content. */
    @Test
    void profileReadsNeverLogRecipeContent(CapturedOutput output) {
        String marker = "Fq" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try (RecipeTestSupport.User owner = RecipeTestSupport.newUser(port, jdbc, "ProfileLog");
                ApiClient visitor = RecipeTestSupport.anonymous(port)) {
            RecipeTestSupport.insertPublicRecipe(jdbc, owner.id(), "Name " + marker, "VEG", Instant.now());
            String profile = "/api/v1/public/profiles/"
                    + jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, owner.id());

            assertThat(visitor.get(profile).status()).isEqualTo(200);
            assertThat(visitor.get(profile + "/recipes").body()).contains(marker);
            assertThat(visitor.get(profile + "/recipes?cursor=" + marker).status())
                    .isEqualTo(400);
        }

        assertThat(output.getAll()).doesNotContain(marker);
    }

    private static void collectTokens(ApiClient client, Set<String> secrets) {
        client.get("/api/v1/session");
        client.sessionCookie().ifPresent(secrets::add);
        client.sessionId().ifPresent(secrets::add);
        client.csrfToken().ifPresent(secrets::add);
    }

    /** 008 FR-015, research R16: photo events carry IDs, codes and sizes, never names, metadata or bytes. */
    @Test
    void photoUploadsNeverLogTheFileNameMetadataOrBytes(CapturedOutput output) {
        String marker = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String fileName = "grandmas-kitchen-" + marker + ".jpg";
        String rejectedName = "bank-statement-" + marker + ".jpg";
        try (RecipeTestSupport.User owner = RecipeTestSupport.newUser(port, jdbc, "PhotoLog")) {
            UUID recipe = RecipeTestSupport.insertRecipe(jdbc, owner.id(), "Dal");
            byte[] upload = com.nikhilamin.cooknote.photo.TestImages.jpegWithExif(
                    com.nikhilamin.cooknote.photo.TestImages.quadrants(320, 240, false), 6);
            String path = "/api/v1/recipes/" + recipe + "/photo";

            assertThat(com.nikhilamin.cooknote.photo.PhotoTestSupport.multipart(
                                    owner.client(),
                                    "PUT",
                                    path,
                                    com.nikhilamin.cooknote.photo.PhotoTestSupport.Part.photo(
                                            upload, "image/jpeg", fileName))
                            .status())
                    .isEqualTo(200);
            assertThat(com.nikhilamin.cooknote.photo.PhotoTestSupport.multipart(
                                    owner.client(),
                                    "PUT",
                                    path,
                                    com.nikhilamin.cooknote.photo.PhotoTestSupport.Part.photo(
                                            com.nikhilamin.cooknote.photo.TestImages.pdf(), "image/jpeg", rejectedName))
                            .status())
                    .isEqualTo(415);
        }

        assertThat(output.getOut())
                .contains("event=PHOTO_ADDED")
                .contains("event=PHOTO_REJECTED code=PHOTO_UNSUPPORTED_TYPE")
                .doesNotContain(marker)
                .doesNotContain(com.nikhilamin.cooknote.photo.TestImages.CAMERA_MAKE)
                .doesNotContain("JFIF")
                .doesNotContain("%PDF");
    }
}
