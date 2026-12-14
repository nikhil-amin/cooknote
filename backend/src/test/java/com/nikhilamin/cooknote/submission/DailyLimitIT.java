package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeIdOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** The daily analysis limit per user, set to 2 here (012 FR-011, FR-012, research R8, R18). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(properties = "cooknote.ai.daily-attempts-per-user=2")
class DailyLimitIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private MutableClock clock;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void drainOtherTestsWork() {
        clock.reset();
        worker.runOnce();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private UUID analysed(ApiClient client) {
        UUID id = submit(client, RECIPE);
        worker.runOnce();
        return id;
    }

    private void useUpTheLimit(ApiClient client) {
        assertThat(status(jdbc, analysed(client))).isEqualTo("SAVED");
        assertThat(status(jdbc, analysed(client))).isEqualTo("SAVED");
    }

    private int usageRows(UUID submission) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM analysis_usage WHERE submission_id = ?", Integer.class, submission);
    }

    private int retryCount(UUID id) {
        return jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id);
    }

    private static Response retry(ApiClient client, UUID id) {
        return client.post("/api/v1/submissions/" + id + "/retry", null);
    }

    @Test
    void overTheLimitANewEntryIsKeptButNotAnalysed() {
        try (ApiClient client = newUser(port, "Keen")) {
            UUID first = analysed(client);
            analysed(client);

            UUID third = analysed(client);

            assertThat(status(jdbc, third)).isEqualTo("FAILED");
            assertThat(attemptCount(jdbc, third)).isEqualTo(1);
            assertThat(usageRows(third)).isZero();
            assertThat(jdbc.queryForObject(
                            "SELECT failure_category FROM analysis_attempt WHERE submission_id = ?",
                            String.class,
                            third))
                    .isEqualTo("DAILY_LIMIT_REACHED");
            JsonNode json = get(client, third).json();
            assertThat(json.path("failure").path("kind").asString()).isEqualTo("DAILY_LIMIT_REACHED");
            JsonNode state = json.path("retry");
            assertThat(state.path("allowed").asBoolean()).isFalse();
            assertThat(state.path("blockedBy").asString()).isEqualTo("DAILY_LIMIT");
            assertThat(state.path("availableInSeconds").asLong()).isBetween(86_300L, 86_400L);
            assertThat(state.path("retriesUsed").asInt()).isZero();

            // Deleting what was analysed gives nothing back.
            assertThat(client.delete("/api/v1/recipes/" + recipeIdOf(jdbc, first))
                            .status())
                    .isEqualTo(204);
            Response refused = retry(client, third);
            assertThat(refused.status()).as(refused.body()).isEqualTo(429);
            assertThat(refused.code()).isEqualTo("DAILY_ANALYSIS_LIMIT_REACHED");
            assertThat(Instant.parse(refused.json().path("availableAt").asString()))
                    .isAfter(Instant.now().plus(Duration.ofHours(23)));
            assertThat(refused.header("Retry-After"))
                    .contains(refused.json().path("retryAfterSeconds").asString());
            assertThat(status(jdbc, third)).isEqualTo("FAILED");
            assertThat(attemptCount(jdbc, third)).isEqualTo(1);

            // A blocked attempt never started a cooldown: once the window has passed, retry at once.
            clock.advance(Duration.ofHours(24).plusSeconds(1));
            assertThat(retry(client, third).status()).isEqualTo(202);
            worker.runOnce();
            assertThat(status(jdbc, third)).isEqualTo("SAVED");
        }
    }

    @Test
    void aBlockedEditGivesItsRetryBack() {
        try (ApiClient client = newUser(port, "Editing")) {
            UUID id = submit(client, RECIPE + "\n#fake:provider-error");
            worker.runOnce();
            analysed(client);

            Response edited = PhotoTestSupport.multipart(
                    client,
                    "PUT",
                    "/api/v1/submissions/" + id,
                    Part.json(
                            "entry",
                            "{\"title\":\"Dal\",\"ingredients\":\"dal\",\"method\":\"Boil it.\",\"version\":0}"));
            assertThat(edited.status()).as(edited.body()).isEqualTo(200);
            worker.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(retryCount(id)).isZero();
            assertThat(usageRows(id)).isEqualTo(1);
            assertThat(get(client, id).json().path("retry").path("blockedBy").asString())
                    .isEqualTo("DAILY_LIMIT");
        }
    }

    @Test
    void anAdministratorsRetryIsNotHeldBackAndDoesNotCount() {
        try (ApiClient client = newUser(port, "Helped");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Helper")) {
            useUpTheLimit(client);
            UUID id = analysed(client);

            assertThat(admin.post("/api/v1/admin/submissions/" + id + "/retry", null)
                            .status())
                    .isEqualTo(202);
            worker.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(jdbc.queryForObject(
                            "SELECT counts_toward_daily_limit FROM analysis_usage WHERE submission_id = ?",
                            Boolean.class,
                            id))
                    .isFalse();
        }
    }
}
