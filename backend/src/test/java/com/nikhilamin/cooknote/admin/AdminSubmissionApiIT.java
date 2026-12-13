package com.nikhilamin.cooknote.admin;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport.AuditRow;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;

/** Submission details for an administrator (FR-012–FR-014; contracts/admin-api.md). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminSubmissionApiIT {

    private static final String PATH = "/api/v1/admin/submissions/";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AnalysisWorker worker;

    private ApiClient admin() {
        return AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Ops");
    }

    @Test
    void aFailedSubmissionShowsItsDetailsAndAttempts() {
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID id = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");

            Response response = admin.get(PATH + id);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            JsonNode json = response.json();
            assertThat(json.size()).isEqualTo(9);
            assertThat(json.path("id").asString()).isEqualTo(id.toString());
            assertThat(json.path("status").asString()).isEqualTo("FAILED");
            assertThat(json.path("ownerUsername").asString())
                    .isEqualTo(
                            owner.get("/api/v1/account").json().path("username").asString());
            assertThat(json.path("submittedAt").asString()).isNotBlank();
            assertThat(json.path("statusChangedAt").asString()).isNotBlank();
            assertThat(json.path("title").asString()).isEqualTo(SubmissionTestSupport.TITLE);
            assertThat(json.path("ingredients").asString()).isEqualTo(SubmissionTestSupport.INGREDIENTS);
            assertThat(json.path("method").asString()).isEqualTo(SubmissionTestSupport.method(jdbc, id));
            assertThat(json.has("photo")).isFalse();
            JsonNode attempt = json.path("attempts").get(0);
            assertThat(json.path("attempts").size()).isEqualTo(1);
            assertThat(attempt.size()).isEqualTo(8);
            assertThat(attempt.path("number").asInt()).isEqualTo(1);
            assertThat(attempt.path("trigger").asString()).isEqualTo("SUBMISSION");
            assertThat(attempt.path("triggeredByUsername").isNull()).isTrue();
            assertThat(attempt.path("startedAt").asString()).isNotBlank();
            assertThat(attempt.path("finishedAt").asString()).isNotBlank();
            assertThat(attempt.path("outcome").asString()).isEqualTo("FAILED");
            assertThat(attempt.path("failureCategory").asString()).isEqualTo("PROVIDER_ERROR");
            assertThat(attempt.path("failureDetail").asString()).isNotBlank();
        }
    }

    @Test
    void anAdminRetryAttemptNamesTheAdministrator() {
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID id = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
            assertThat(admin.post(PATH + id + "/retry", null).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);

            JsonNode attempts = admin.get(PATH + id).json().path("attempts");

            assertThat(attempts.size()).isEqualTo(2);
            assertThat(attempts.get(1).path("trigger").asString()).isEqualTo("ADMIN_RETRY");
            assertThat(attempts.get(1).path("triggeredByUsername").asString())
                    .isEqualTo(
                            admin.get("/api/v1/account").json().path("username").asString());
            assertThat(attempts.get(0).path("triggeredByUsername").isNull()).isTrue();
        }
    }

    @Test
    void theTextsComeBackUnchanged() {
        String text = "Chop <b>onions</b> & fry.\n\n  Add \"ghee\" 🧅\ttill golden.\n#fake:provider-error";
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID id = SubmissionTestSupport.submit(owner, text);

            assertThat(admin.get(PATH + id).json().path("method").asString()).isEqualTo(text);
            AdminTestSupport.analyse(jdbc, worker, id);
        }
    }

    @Test
    void anOldEntryHasNoTitleOrIngredients() {
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID existing = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                            status_changed_at, next_attempt_trigger, last_failed_at,
                                            last_failure_category)
                    SELECT ?, owner_id, 'Boil water.', gen_random_uuid(), 'FAILED', now(), now(), 'SUBMISSION',
                           now(), 'PROVIDER_ERROR'
                      FROM submission WHERE id = ?
                    """, id, existing);

            JsonNode json = admin.get(PATH + id).json();

            assertThat(json.get("title").isNull()).isTrue();
            assertThat(json.get("ingredients").isNull()).isTrue();
            assertThat(json.path("method").asString()).isEqualTo("Boil water.");
        }
    }

    private static String problemWithoutAddress(Response response) {
        assertThat(response.status()).isEqualTo(404);
        assertThat(response.code()).isEqualTo("SUBMISSION_NOT_FOUND");
        return response.body().replaceAll("\"instance\":\"[^\"]*\"", "");
    }

    @Test
    void savedUnknownAndMalformedIdsLookTheSame() {
        try (ApiClient admin = admin();
                RecipeTestSupport.User cook = RecipeTestSupport.newUser(port, jdbc, "Saver")) {
            UUID recipe = RecipeTestSupport.insertRecipe(jdbc, cook.id(), "Saved dal");
            UUID saved = RecipeTestSupport.sourceSubmission(jdbc, recipe);

            String savedBody = problemWithoutAddress(admin.get(PATH + saved));

            assertThat(problemWithoutAddress(admin.get(PATH + UUID.randomUUID())))
                    .isEqualTo(savedBody);
            assertThat(problemWithoutAddress(admin.get(PATH + "not-an-id"))).isEqualTo(savedBody);
        }
    }

    @Test
    void theStatusShowsNoContentAndIsNotAudited() {
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
            String ownerName =
                    owner.get("/api/v1/account").json().path("username").asString();

            Response response = admin.get(PATH + id + "/status");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            JsonNode json = response.json();
            assertThat(json.size()).isEqualTo(3);
            assertThat(json.path("id").asString()).isEqualTo(id.toString());
            assertThat(json.path("status").asString()).isEqualTo("FAILED");
            assertThat(json.path("statusChangedAt").asString())
                    .isEqualTo(
                            admin.get(PATH + id).json().path("statusChangedAt").asString());
            assertThat(response.body()).doesNotContain(ownerName, "#fake");
            // Only the details read above is audited, not the status reads.
            admin.get(PATH + id + "/status");
            assertThat(auditEntries(jdbc, adminId))
                    .filteredOn(entry -> entry.action().equals("SUBMISSION_VIEWED"))
                    .hasSize(1);
        }
    }

    @Test
    void theStatusOfSavedUnknownAndMalformedIdsLooksTheSame() {
        try (ApiClient admin = admin();
                RecipeTestSupport.User cook = RecipeTestSupport.newUser(port, jdbc, "Saver")) {
            UUID recipe = RecipeTestSupport.insertRecipe(jdbc, cook.id(), "Saved dal");
            UUID saved = RecipeTestSupport.sourceSubmission(jdbc, recipe);

            String savedBody = problemWithoutAddress(admin.get(PATH + saved + "/status"));

            assertThat(problemWithoutAddress(admin.get(PATH + UUID.randomUUID() + "/status")))
                    .isEqualTo(savedBody);
            assertThat(problemWithoutAddress(admin.get(PATH + "not-an-id/status")))
                    .isEqualTo(savedBody);
        }
    }

    @Test
    void everyViewAndEveryRefusalIsAudited() {
        try (ApiClient admin = admin();
                ApiClient owner = SubmissionTestSupport.newUser(port, "Owner")) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = AdminTestSupport.failedSubmission(owner, jdbc, worker, "provider-error");
            UUID unknown = UUID.randomUUID();

            admin.get(PATH + id);
            admin.get(PATH + unknown);

            assertThat(auditEntries(jdbc, adminId))
                    .filteredOn(entry -> entry.action().equals("SUBMISSION_VIEWED"))
                    .containsExactly(
                            new AuditRow("ADMIN", adminId, "SUBMISSION_VIEWED", "SUBMISSION", id, "SUCCESS", null),
                            new AuditRow(
                                    "ADMIN",
                                    adminId,
                                    "SUBMISSION_VIEWED",
                                    "SUBMISSION",
                                    unknown,
                                    "REFUSED",
                                    "SUBMISSION_NOT_FOUND"));
        }
    }
}
