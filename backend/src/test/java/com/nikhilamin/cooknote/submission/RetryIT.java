package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.ownerOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.saveBody;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository.AttemptRow;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Owner retry (FR-015–FR-018, SC-004; spec US2 scenarios 3–8). Defaults: 60 s cooldown, 5 retries. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class RetryIT {

    private static final Duration PAST_COOLDOWN = Duration.ofSeconds(61);

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private AnalysisAttemptRepository attempts;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private UUID failedSubmission(ApiClient client, String directive) {
        UUID id = submit(client, RECIPE + "\n#fake:" + directive);
        worker.runOnce();
        assertThat(status(jdbc, id)).isEqualTo("FAILED");
        return id;
    }

    private static Response retry(ApiClient client, UUID id) {
        return client.post("/api/v1/submissions/" + id + "/retry", null);
    }

    @Test
    void retryDuringTheCooldownIsRefusedAndChangesNothing() {
        try (ApiClient client = newUser(port, "Eager")) {
            UUID id = failedSubmission(client, "provider-error");
            JsonNode before = get(client, id).json();
            assertThat(before.path("retry").path("allowed").asBoolean()).isFalse();
            assertThat(before.path("retry").path("availableInSeconds").asLong()).isBetween(1L, 60L);

            Response response = retry(client, id);

            assertThat(response.status()).isEqualTo(429);
            assertThat(response.code()).isEqualTo("RETRY_NOT_YET_AVAILABLE");
            long seconds = response.json().path("retryAfterSeconds").asLong();
            assertThat(seconds).isBetween(1L, 60L);
            assertThat(response.header("Retry-After")).contains(Long.toString(seconds));
            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id))
                    .isZero();
        }
    }

    @Test
    void retryAfterTheCooldownQueuesANewOwnerAttempt() {
        try (ApiClient client = newUser(port, "Patient")) {
            UUID id = failedSubmission(client, "provider-error");
            clock.advance(PAST_COOLDOWN);
            assertThat(get(client, id).json().path("retry").path("allowed").asBoolean())
                    .isTrue();

            Response response = retry(client, id);

            assertThat(response.status()).isEqualTo(202);
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id))
                    .isEqualTo(1);

            worker.runOnce();
            List<AttemptRow> rows = attempts.findAll(id);
            assertThat(rows).hasSize(2);
            assertThat(rows.get(1).trigger()).isEqualTo(AttemptTrigger.OWNER_RETRY);
            assertThat(rows.get(1).triggeredBy()).isEqualTo(ownerOf(jdbc, id));
            assertThat(get(client, id).json().path("retry").path("retriesUsed").asInt())
                    .isEqualTo(1);
        }
    }

    @Test
    void twoParallelRetriesStartOneAnalysis() throws Exception {
        try (ApiClient first = newUser(port, "Double")) {
            UUID id = failedSubmission(first, "provider-error");
            clock.advance(PAST_COOLDOWN);
            try (ApiClient second = SubmissionTestSupport.sameUser(port, jdbc, ownerOf(jdbc, id))) {
                first.get("/api/v1/session");
                second.get("/api/v1/session");
                CountDownLatch go = new CountDownLatch(1);
                Response a;
                Response b;
                try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                    Future<Response> fa = pool.submit(() -> {
                        go.await();
                        return retry(first, id);
                    });
                    Future<Response> fb = pool.submit(() -> {
                        go.await();
                        return retry(second, id);
                    });
                    go.countDown();
                    a = fa.get(30, TimeUnit.SECONDS);
                    b = fb.get(30, TimeUnit.SECONDS);
                }

                assertThat(List.of(a.status(), b.status())).containsExactlyInAnyOrder(202, 200);
                assertThat(a.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
                assertThat(b.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
                assertThat(jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id))
                        .isEqualTo(1);
                worker.runOnce();
                assertThat(SubmissionTestSupport.attemptCount(jdbc, id)).isEqualTo(2);
            }
        }
    }

    @Test
    void afterFiveRetriesTheLimitIsReached() {
        try (ApiClient client = newUser(port, "Stubborn")) {
            UUID id = failedSubmission(client, "provider-error");
            for (int i = 1; i <= 5; i++) {
                clock.advance(PAST_COOLDOWN);
                assertThat(retry(client, id).status()).as("retry %d", i).isEqualTo(202);
                worker.runOnce();
                assertThat(status(jdbc, id)).isEqualTo("FAILED");
            }
            clock.advance(PAST_COOLDOWN);

            Response refused = retry(client, id);

            assertThat(refused.status()).isEqualTo(409);
            assertThat(refused.code()).isEqualTo("RETRY_LIMIT_REACHED");
            JsonNode retry = get(client, id).json().path("retry");
            assertThat(retry.path("allowed").asBoolean()).isFalse();
            assertThat(retry.path("availableInSeconds").isNull()).isTrue();
            assertThat(retry.path("retriesUsed").asInt()).isEqualTo(5);
            assertThat(retry.path("maxRetries").asInt()).isEqualTo(5);
            assertThat(SubmissionTestSupport.attemptCount(jdbc, id)).isEqualTo(6);
        }
    }

    @Test
    void retryOfAReadyOrSavedSubmissionIsAConflict() {
        try (ApiClient client = newUser(port, "Done")) {
            UUID id = submit(client, RECIPE);
            worker.runOnce();

            Response ready = retry(client, id);
            assertThat(ready.status()).isEqualTo(409);
            assertThat(ready.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");
            assertThat(ready.json().path("currentStatus").asString()).isEqualTo("ANALYSIS_READY");

            assertThat(client.post("/api/v1/submissions/" + id + "/recipe", saveBody("Dal"))
                            .status())
                    .isEqualTo(201);
            Response saved = retry(client, id);
            assertThat(saved.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");
            assertThat(saved.json().path("currentStatus").asString()).isEqualTo("SAVED");
        }
    }

    @Test
    void retryOfAPendingSubmissionAnswersItsCurrentState() {
        try (ApiClient client = newUser(port, "Queued")) {
            UUID id = submit(client, RECIPE);

            Response response = retry(client, id);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            worker.runOnce();
        }
    }

    @Test
    void aSuccessfulRetryOffersADraftToTheOwnerOnly() {
        try (ApiClient owner = newUser(port, "Lucky");
                ApiClient stranger = newUser(port, "Stranger")) {
            UUID id = failedSubmission(owner, "provider-error-once");
            clock.advance(PAST_COOLDOWN);
            assertThat(retry(owner, id).status()).isEqualTo(202);

            worker.runOnce();

            JsonNode json = get(owner, id).json();
            assertThat(json.path("status").asString()).isEqualTo("ANALYSIS_READY");
            assertThat(json.path("draft").path("steps").isEmpty()).isFalse();
            assertThat(get(stranger, id).status()).isEqualTo(404);
            assertThat(recipeCount(jdbc, id)).isZero();
        }
    }
}
