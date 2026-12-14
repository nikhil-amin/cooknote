package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 014 spec US1 (FR-003 to FR-006): with no analyzer configured, entries wait; nothing is claimed,
 * recorded or failed, retries are refused, and interrupted entries go back to waiting.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        args = {"--cooknote.test.simulated-provider=false", "--spring.ai.model.chat=none"})
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class NotConfiguredIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private AnalysisRecovery recovery;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ApplicationContext context;

    private int usageRows(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM analysis_usage WHERE submission_id = ?", Integer.class, id);
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id);
    }

    /** As an analysis made under an earlier configuration would have left it. */
    private void markFailed(UUID id) {
        jdbc.update(
                "UPDATE submission SET status = 'FAILED', last_failure_category = 'PROVIDER_ERROR',"
                        + " last_failed_at = now() - interval '1 hour', attempt_count = 1 WHERE id = ?",
                id);
    }

    @Test
    void thereIsNoAnalyzerAndNoModel() {
        assertThat(context.getBeanNamesForType(RecipeAnalyzer.class)).isEmpty();
        assertThat(context.getBeanNamesForType(ChatModel.class)).isEmpty();
    }

    @Test
    void aNewEntryWaitsAndCostsNothing() {
        try (ApiClient client = newUser(port, "Waiting")) {
            UUID id = submit(client, RECIPE);

            assertThat(worker.runOnce()).isZero();
            assertThat(worker.claim(10)).isEmpty();

            assertThat(status(jdbc, id)).isEqualTo("PENDING_ANALYSIS");
            assertThat(attemptCount(jdbc, id)).isZero();
            assertThat(usageRows(id)).isZero();
        }
    }

    @Test
    void aWaitingEntryCanBeChangedAndDeleted() {
        try (ApiClient client = newUser(port, "Changing")) {
            UUID id = submit(client, RECIPE);
            String edit = "{\"title\":\"New title\",\"ingredients\":\"salt\",\"method\":\"Boil.\",\"version\":0}";

            Response edited = PhotoTestSupport.multipart(
                    client, "PUT", "/api/v1/submissions/" + id, PhotoTestSupport.Part.json("entry", edit));

            assertThat(edited.status()).as(edited.body()).isEqualTo(200);
            assertThat(status(jdbc, id)).isEqualTo("PENDING_ANALYSIS");
            assertThat(client.delete("/api/v1/submissions/" + id).status()).isEqualTo(204);
        }
    }

    @Test
    void anOwnerRetryIsRefusedAndChangesNothing() {
        try (ApiClient client = newUser(port, "Retrying")) {
            UUID id = submit(client, RECIPE);
            markFailed(id);
            Map<String, Object> before = row(id);
            var json = get(client, id).json();
            assertThat(json.path("retry").path("allowed").asBoolean()).isFalse();
            assertThat(json.path("retry").path("blockedBy").asString()).isEqualTo("NOT_CONFIGURED");
            assertThat(json.path("retry").path("availableInSeconds").isNull()).isTrue();

            Response refused = client.post("/api/v1/submissions/" + id + "/retry", null);

            assertThat(refused.status()).as(refused.body()).isEqualTo(503);
            assertThat(refused.code()).isEqualTo("ANALYSIS_NOT_CONFIGURED");
            assertThat(refused.json().path("detail").asString())
                    .isEqualTo("AI analysis is not set up yet. Your recipe will be analysed once it is.");
            assertThat(refused.header("Retry-After")).isEmpty();
            assertThat(row(id)).isEqualTo(before);
            assertThat(attemptCount(jdbc, id)).isZero();
        }
    }

    @Test
    void anAdministratorRetryIsRefusedTooAndAudited() {
        try (ApiClient client = newUser(port, "Stuck");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Unset")) {
            UUID id = submit(client, RECIPE);
            markFailed(id);
            Map<String, Object> before = row(id);

            Response refused = admin.post("/api/v1/admin/submissions/" + id + "/retry", null);

            assertThat(refused.status()).as(refused.body()).isEqualTo(503);
            assertThat(refused.code()).isEqualTo("ANALYSIS_NOT_CONFIGURED");
            assertThat(row(id)).isEqualTo(before);
            assertThat(AdminTestSupport.auditEntriesFor(jdbc, id))
                    .singleElement()
                    .satisfies(entry ->
                            assertThat(entry.toString()).contains("RETRY_REQUESTED", "ANALYSIS_NOT_CONFIGURED"));
        }
    }

    @Test
    void anInterruptedEntryNeverFailsForTheMissingAnalyzer() {
        try (ApiClient client = newUser(port, "Interrupted")) {
            UUID id = submit(client, RECIPE);
            // Claimed under an earlier configuration, with its recoveries already used up.
            jdbc.update(
                    "UPDATE submission SET status = 'PROCESSING', attempt_count = 1, recovery_count = 3,"
                            + " lease_expires_at = now() - ? * interval '1 second' WHERE id = ?",
                    Duration.ofHours(1).toSeconds(),
                    id);

            recovery.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("PENDING_ANALYSIS");
            assertThat(row(id).get("last_failure_category")).isNull();
        }
    }

    @Test
    void theEntryFormAndTheDashboardAreToldItIsNotSetUp() {
        try (ApiClient client = newUser(port, "Told");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Informed")) {
            var settings = client.get("/api/v1/submissions/settings").json();
            assertThat(settings.path("aiConfigured").asBoolean()).isFalse();
            assertThat(settings.path("aiProvider").isNull()).isTrue();
            assertThat(settings.path("aiLocal").asBoolean()).isFalse();
            assertThat(admin.get("/api/v1/admin/dashboard")
                            .json()
                            .path("ai")
                            .path("configured")
                            .asBoolean())
                    .isFalse();
        }
    }
}
