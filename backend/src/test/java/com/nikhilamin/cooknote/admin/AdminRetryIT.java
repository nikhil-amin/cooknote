package com.nikhilamin.cooknote.admin;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport.AuditRow;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository.AttemptRow;
import com.nikhilamin.cooknote.submission.AnalysisRecovery;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.AttemptTrigger;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Administrator retry (FR-015, FR-016, SC-008; research R5). The owner limits are the defaults:
 * 60 s cooldown, 5 retries.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class AdminRetryIT {

    private static final Duration PAST_COOLDOWN = Duration.ofSeconds(61);
    private static final int ROUNDS = 50;

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private AnalysisRecovery recovery;

    @Autowired
    private AnalysisAttemptRepository attempts;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private ApiClient admin() {
        return AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Ops");
    }

    private ApiClient owner() {
        return SubmissionTestSupport.newUser(port, "Owner");
    }

    private UUID failed(ApiClient owner, String mode) {
        return AdminTestSupport.failedSubmission(owner, jdbc, worker, mode);
    }

    private static Response retry(ApiClient admin, UUID id) {
        return admin.post("/api/v1/admin/submissions/" + id + "/retry", null);
    }

    private int retryCount(UUID id) {
        return jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id);
    }

    @Test
    void anAcceptedRetryQueuesAnAdminAttemptWithoutUsingTheOwnersRetries() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = failed(owner, "provider-error");

            Response response = retry(admin, id);

            assertThat(response.status()).isEqualTo(202);
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(response.json().path("attempts").size()).isEqualTo(1);
            Map<String, Object> row = jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id);
            assertThat(row.get("next_attempt_trigger")).isEqualTo("ADMIN_RETRY");
            assertThat(row.get("next_attempt_triggered_by")).isEqualTo(adminId);
            assertThat(retryCount(id)).isZero();

            AdminTestSupport.analyse(jdbc, worker, id);

            List<AttemptRow> history = attempts.findAll(id);
            assertThat(history).hasSize(2);
            assertThat(history.get(1).trigger()).isEqualTo(AttemptTrigger.ADMIN_RETRY);
            assertThat(history.get(1).triggeredBy()).isEqualTo(adminId);
            assertThat(SubmissionTestSupport.get(owner, id)
                            .json()
                            .path("retry")
                            .path("retriesUsed")
                            .asInt())
                    .isZero();
        }
    }

    @Test
    void theOwnersCooldownAndLimitDoNotApply() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID id = failed(owner, "provider-error");
            // Inside the cooldown.
            assertThat(retry(admin, id).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);
            jdbc.update("UPDATE submission SET retry_count = 5 WHERE id = ?", id);

            assertThat(retry(admin, id).status()).isEqualTo(202);
            assertThat(retryCount(id)).isEqualTo(5);
            AdminTestSupport.analyse(jdbc, worker, id);
        }
    }

    private Object lastFailedAt(UUID id) {
        return jdbc.queryForObject("SELECT last_failed_at FROM submission WHERE id = ?", Object.class, id);
    }

    private static Response ownerRetry(ApiClient owner, UUID id) {
        return owner.post("/api/v1/submissions/" + id + "/retry", null);
    }

    @Test
    void aFailedAdminRetryLeavesTheOwnersCooldownAlone() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID id = failed(owner, "provider-error");
            Object ownersFailure = lastFailedAt(id);
            clock.advance(PAST_COOLDOWN);

            assertThat(retry(admin, id).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(lastFailedAt(id)).isEqualTo(ownersFailure);
            assertThat(SubmissionTestSupport.get(owner, id)
                            .json()
                            .path("retry")
                            .path("availableInSeconds")
                            .asInt())
                    .isZero();
            // The owner's cooldown had ended before the administrator's attempt and still has.
            assertThat(ownerRetry(owner, id).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);
            // The owner's own failure starts the cooldown as before.
            assertThat(lastFailedAt(id)).isNotEqualTo(ownersFailure);
            assertThat(ownerRetry(owner, id).code()).isEqualTo("RETRY_NOT_YET_AVAILABLE");
        }
    }

    @Test
    void aRecoveredAdminAttemptThatFailsLeavesTheOwnersCooldownAlone() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = failed(owner, "provider-error");
            Object ownersFailure = lastFailedAt(id);
            clock.advance(PAST_COOLDOWN);
            assertThat(retry(admin, id).status()).isEqualTo(202);
            worker.claim(50);

            clock.advance(Duration.ofMinutes(3));
            recovery.runOnce();
            AdminTestSupport.analyse(jdbc, worker, id);

            List<AttemptRow> history = attempts.findAll(id);
            assertThat(history).hasSize(3);
            assertThat(history.get(2).trigger()).isEqualTo(AttemptTrigger.RECOVERY);
            assertThat(history.get(2).triggeredBy()).isEqualTo(adminId);
            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(lastFailedAt(id)).isEqualTo(ownersFailure);
            assertThat(ownerRetry(owner, id).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);
        }
    }

    @Test
    void theOwnerGetsTheDraftAndNothingIsSaved() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID id = failed(owner, "provider-error-once");

            assertThat(retry(admin, id).status()).isEqualTo(202);
            AdminTestSupport.analyse(jdbc, worker, id);

            var view = SubmissionTestSupport.get(owner, id).json();
            assertThat(view.path("status").asString()).isEqualTo("ANALYSIS_READY");
            assertThat(view.path("draft").path("steps").isEmpty()).isFalse();
            assertThat(recipeCount(jdbc, id)).isZero();
        }
    }

    @Test
    void aQueuedOrRunningSubmissionAnswersItsStateAndChangesNothing() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID id = SubmissionTestSupport.submit(owner, SubmissionTestSupport.RECIPE);
            Map<String, Object> before = jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id);

            Response queued = retry(admin, id);

            assertThat(queued.status()).isEqualTo(200);
            assertThat(queued.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id))
                    .isEqualTo(before);

            worker.claim(50);
            Response running = retry(admin, id);
            assertThat(running.status()).isEqualTo(200);
            assertThat(running.json().path("status").asString()).isEqualTo("PROCESSING");

            // Leave nothing claimed behind for other tests.
            clock.advance(Duration.ofMinutes(3));
            recovery.runOnce();
            worker.runOnce();
        }
    }

    @Test
    void aReadySubmissionIsAConflictAndSavedOrUnknownAreNotFound() {
        try (ApiClient admin = admin();
                ApiClient owner = owner();
                RecipeTestSupport.User cook = RecipeTestSupport.newUser(port, jdbc, "Saver")) {
            UUID ready = SubmissionTestSupport.submit(owner, SubmissionTestSupport.RECIPE);
            AdminTestSupport.analyse(jdbc, worker, ready);
            UUID recipe = RecipeTestSupport.insertRecipe(jdbc, cook.id(), "Saved dal");
            UUID saved = RecipeTestSupport.sourceSubmission(jdbc, recipe);

            Response conflict = retry(admin, ready);

            assertThat(conflict.status()).isEqualTo(409);
            assertThat(conflict.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");
            assertThat(conflict.json().path("currentStatus").asString()).isEqualTo("ANALYSIS_READY");
            assertThat(retry(admin, saved).code()).isEqualTo("SUBMISSION_NOT_FOUND");
            assertThat(retry(admin, UUID.randomUUID()).status()).isEqualTo(404);
            assertThat(status(jdbc, saved)).isEqualTo("SAVED");
        }
    }

    @Test
    void anInterruptedAdminAttemptIsRecovered() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID id = failed(owner, "provider-error-once");
            assertThat(retry(admin, id).status()).isEqualTo(202);
            worker.claim(50);
            assertThat(status(jdbc, id)).isEqualTo("PROCESSING");

            clock.advance(Duration.ofMinutes(3));
            recovery.runOnce();
            worker.runOnce();

            List<AttemptRow> history = attempts.findAll(id);
            assertThat(history).hasSize(3);
            assertThat(history.get(1).trigger()).isEqualTo(AttemptTrigger.ADMIN_RETRY);
            assertThat(history.get(1).failureDetail()).isEqualTo("lease expired");
            assertThat(history.get(2).trigger()).isEqualTo(AttemptTrigger.RECOVERY);
            assertThat(status(jdbc, id)).isEqualTo("ANALYSIS_READY");
        }
    }

    /** Both requests start together; the pool and latch make the race real. */
    private static List<Response> together(Supplier<Response> first, Supplier<Response> second) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Response> a = pool.submit(() -> {
                go.await();
                return first.get();
            });
            Future<Response> b = pool.submit(() -> {
                go.await();
                return second.get();
            });
            go.countDown();
            return List.of(a.get(30, TimeUnit.SECONDS), b.get(30, TimeUnit.SECONDS));
        }
    }

    private void assertOneNewAttempt(List<Response> responses, UUID id, int round) {
        assertThat(responses.stream().map(Response::status))
                .as("round %d", round)
                .containsExactlyInAnyOrder(202, 200);
        AdminTestSupport.analyse(jdbc, worker, id);
        assertThat(attemptCount(jdbc, id)).as("round %d", round).isEqualTo(2);
    }

    @Test
    void anOwnerAndAnAdministratorRetryingTogetherStartOneAnalysis() throws Exception {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            for (int round = 1; round <= ROUNDS; round++) {
                UUID id = failed(owner, "provider-error");
                clock.advance(PAST_COOLDOWN);

                List<Response> responses = together(
                        () -> owner.post("/api/v1/submissions/" + id + "/retry", null), () -> retry(admin, id));

                assertOneNewAttempt(responses, id, round);
            }
        }
    }

    @Test
    void twoAdministratorsRetryingTogetherStartOneAnalysis() throws Exception {
        try (ApiClient first = admin();
                ApiClient second = admin();
                ApiClient owner = owner()) {
            for (int round = 1; round <= ROUNDS; round++) {
                UUID id = failed(owner, "provider-error");

                List<Response> responses = together(() -> retry(first, id), () -> retry(second, id));

                assertOneNewAttempt(responses, id, round);
            }
        }
    }

    @Test
    void everyRequestLeavesOneAuditEntry() {
        try (ApiClient admin = admin();
                ApiClient owner = owner()) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            UUID id = failed(owner, "provider-error-once");
            UUID unknown = UUID.randomUUID();

            retry(admin, id);
            retry(admin, id);
            AdminTestSupport.analyse(jdbc, worker, id);
            retry(admin, id);
            retry(admin, unknown);

            assertThat(auditEntries(jdbc, adminId))
                    .filteredOn(entry -> entry.action().equals("RETRY_REQUESTED"))
                    .containsExactly(
                            entry(adminId, id, "SUCCESS", null),
                            entry(adminId, id, "SUCCESS", null),
                            entry(adminId, id, "REFUSED", "SUBMISSION_STATUS_CONFLICT"),
                            entry(adminId, unknown, "REFUSED", "SUBMISSION_NOT_FOUND"));
        }
    }

    private static AuditRow entry(UUID admin, UUID target, String outcome, String reason) {
        return new AuditRow("ADMIN", admin, "RETRY_REQUESTED", "SUBMISSION", target, outcome, reason);
    }
}
