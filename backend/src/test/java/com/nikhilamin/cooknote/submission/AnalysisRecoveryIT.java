package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.method;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository.AttemptRow;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.analysis.StubAnthropicServer;
import com.nikhilamin.cooknote.submission.analysis.StubOpenAiServer;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Automatic recovery of interrupted analyses (FR-019, SC-003; spec US4 scenarios 1–3). Rows are
 * put into PROCESSING by claiming them directly, without running the analyzer, so no thread
 * blocks; the clock is then moved past the 2-minute lease.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class AnalysisRecoveryIT {

    private static final Duration LEASE = Duration.ofMinutes(2);
    private static final Duration PAST_LEASE = Duration.ofMinutes(3);

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SubmissionRepository submissions;

    @Autowired
    private AnalysisAttemptRepository attempts;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private AnalysisRecovery recovery;

    @Autowired
    private MutableClock clock;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private ConfigurableApplicationContext context;

    @BeforeEach
    void drainPendingWork() {
        clock.reset();
        worker.runOnce();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Autowired
    private AiProperties ai;

    @Test
    void recoveringACrashedAttemptRecordsAnEstimateAndTheNextOneDoesNotCount() {
        try (ApiClient client = newUser(port, "Billed")) {
            UUID id = submit(client, RECIPE);
            UUID owner = SubmissionTestSupport.ownerOf(jdbc, id);
            worker.claim(10);
            clock.advance(PAST_LEASE);

            recovery.runOnce();

            Map<String, Object> first =
                    jdbc.queryForMap("SELECT * FROM analysis_usage WHERE submission_id = ? AND attempt_no = 1", id);
            assertThat(first.get("user_id")).isEqualTo(owner);
            assertThat(first.get("finished_at")).isNotNull();
            assertThat(first.get("usage_estimated")).isEqualTo(true);
            assertThat(first.get("output_tokens")).isEqualTo(ai.maxOutputTokens());
            assertThat((Integer) first.get("input_tokens")).isPositive();

            worker.runOnce();

            assertThat(jdbc.queryForObject(
                            "SELECT counts_toward_daily_limit FROM analysis_usage"
                                    + " WHERE submission_id = ? AND attempt_no = 2",
                            Boolean.class,
                            id))
                    .isFalse();
        }
    }

    /** Claims the only pending submission directly, as a crashed worker would have. */
    private Claimed claimWithoutAnalysing(UUID id) {
        Claimed claimed = transaction.execute(status -> {
            List<Claimed> rows = submissions.claim(10, clock.instant(), LEASE);
            for (Claimed row : rows) {
                attempts.insertInProgress(row.id(), row.attemptNo(), row.trigger(), row.triggeredBy(), clock.instant());
            }
            return rows.stream().filter(row -> row.id().equals(id)).findFirst().orElseThrow();
        });
        assertThat(status(jdbc, id)).isEqualTo("PROCESSING");
        return claimed;
    }

    private Map<String, Object> row(UUID id) {
        return jdbc.queryForMap("SELECT * FROM submission WHERE id = ?", id);
    }

    @Test
    void expiredLeaseIsInterruptedAndQueuedAgain() {
        try (ApiClient client = newUser(port, "Crashed")) {
            UUID id = submit(client, RECIPE);
            claimWithoutAnalysing(id);
            clock.advance(PAST_LEASE);

            recovery.runOnce();

            AttemptRow first = attempts.findAll(id).getFirst();
            assertThat(first.outcome()).isEqualTo(AttemptOutcome.INTERRUPTED);
            assertThat(first.failureCategory()).isEqualTo(FailureCategory.INTERRUPTED);
            assertThat(first.finishedAt()).isNotNull();
            Map<String, Object> row = row(id);
            assertThat(row.get("status")).isEqualTo("PENDING_ANALYSIS");
            assertThat(row.get("lease_expires_at")).isNull();
            assertThat(row.get("recovery_count")).isEqualTo(1);
            assertThat(row.get("retry_count"))
                    .as("recoveries are not owner retries")
                    .isEqualTo(0);

            worker.runOnce();

            List<AttemptRow> all = attempts.findAll(id);
            assertThat(all).hasSize(2);
            assertThat(all.get(1).trigger()).isEqualTo(AttemptTrigger.RECOVERY);
            assertThat(all.get(1).triggeredBy()).isNull();
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(method(jdbc, id)).isEqualTo(RECIPE);
        }
    }

    @Test
    void beyondTheRecoveryLimitTheSubmissionFailsAndCanBeRetried() {
        try (ApiClient client = newUser(port, "Unlucky")) {
            String text = "  Recovered\r\ntext 🍅 " + UUID.randomUUID() + "  ";
            UUID id = submit(client, text);
            for (int i = 1; i <= 3; i++) {
                claimWithoutAnalysing(id);
                clock.advance(PAST_LEASE);
                recovery.runOnce();
                assertThat(status(jdbc, id)).as("recovery %d", i).isEqualTo("PENDING_ANALYSIS");
            }
            claimWithoutAnalysing(id);
            clock.advance(PAST_LEASE);

            recovery.runOnce();

            Map<String, Object> row = row(id);
            assertThat(row.get("status")).isEqualTo("FAILED");
            assertThat(row.get("last_failure_category")).isEqualTo("INTERRUPTED");
            assertThat(row.get("last_failed_at")).isNotNull();
            assertThat(row.get("lease_expires_at")).isNull();
            assertThat(row.get("recovery_count")).isEqualTo(3);
            assertThat(attempts.findAll(id))
                    .hasSize(4)
                    .allSatisfy(attempt -> assertThat(attempt.outcome()).isEqualTo(AttemptOutcome.INTERRUPTED));
            assertThat(method(jdbc, id)).isEqualTo(text);
            assertThat(SubmissionTestSupport.get(client, id)
                            .json()
                            .path("failure")
                            .path("kind")
                            .asString())
                    .isEqualTo("ANALYSER_UNAVAILABLE");

            clock.advance(Duration.ofSeconds(61));
            assertThat(client.post("/api/v1/submissions/" + id + "/retry", null).status())
                    .isEqualTo(202);
            worker.runOnce();
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(method(jdbc, id)).isEqualTo(text);
        }
    }

    @Test
    void aLeaseThatHasNotExpiredIsLeftAlone() {
        try (ApiClient client = newUser(port, "Busy")) {
            UUID id = submit(client, RECIPE);
            Claimed claimed = claimWithoutAnalysing(id);
            clock.advance(Duration.ofMinutes(1));

            recovery.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("PROCESSING");
            assertThat(attempts.findAll(id).getFirst().outcome()).isEqualTo(AttemptOutcome.IN_PROGRESS);
            worker.processClaimed(claimed);
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
        }
    }

    @Test
    void recoveryAlsoRunsWhenTheApplicationIsReady() {
        try (ApiClient client = newUser(port, "Restarted")) {
            UUID id = submit(client, RECIPE);
            claimWithoutAnalysing(id);
            clock.advance(PAST_LEASE);

            context.publishEvent(
                    new ApplicationReadyEvent(new SpringApplication(), new String[0], context, Duration.ZERO));

            assertThat(status(jdbc, id)).isEqualTo("PENDING_ANALYSIS");
            worker.runOnce();
        }
    }

    @Test
    void aLateResultOfARecoveredAttemptIsDiscarded() {
        try (ApiClient client = newUser(port, "Late")) {
            UUID id = submit(client, RECIPE);
            Claimed stale = claimWithoutAnalysing(id);
            clock.advance(PAST_LEASE);
            recovery.runOnce();
            Claimed current = claimWithoutAnalysing(id);
            assertThat(current.attemptNo()).isEqualTo(stale.attemptNo() + 1);

            int updated =
                    transaction.execute(status -> submissions.completeSaved(id, stale.attemptNo(), clock.instant()));
            worker.processClaimed(stale);

            assertThat(updated).isZero();
            assertThat(status(jdbc, id)).isEqualTo("PROCESSING");
            worker.processClaimed(current);
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(SubmissionTestSupport.recipeCount(jdbc, id)).isEqualTo(1);
            assertThat(method(jdbc, id)).isEqualTo(RECIPE);
        }
    }

    /** 014 FR-007: what waited while nothing was set up is analysed after a restart that sets one up. */
    @Test
    void anEntryLeftWaitingIsAnalysedOnceAnAnalyzerIsConfigured() {
        UUID id;
        try (ConfigurableApplicationContext unset =
                        StubAnthropicServer.startApplication(List.of("--spring.ai.model.chat=none"));
                ApiClient client = newUser(portOf(unset), "Patient")) {
            id = submit(client, RECIPE);
            unset.getBean(AnalysisWorker.class).runOnce();
            assertThat(status(jdbc, id)).isEqualTo("PENDING_ANALYSIS");
        }

        try (StubOpenAiServer stub = new StubOpenAiServer();
                ConfigurableApplicationContext set = StubAnthropicServer.startApplication(List.of(
                        "--spring.ai.model.chat=openai",
                        "--COOKNOTE_AI_MODEL=llama-test",
                        "--COOKNOTE_AI_BASE_URL=" + stub.baseUrl(),
                        "--COOKNOTE_AI_API_KEY=" + StubOpenAiServer.KEY))) {
            set.getBean(AnalysisWorker.class).runOnce();

            assertThat(status(jdbc, id)).isEqualTo("SAVED");
        }
    }

    private static int portOf(ConfigurableApplicationContext app) {
        return Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port"));
    }
}
