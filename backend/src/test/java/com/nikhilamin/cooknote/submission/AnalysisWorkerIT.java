package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.method;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.ownerOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository.AttemptRow;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerResult;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.analysis.FakeRecipeAnalyzer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;

/**
 * Background analysis: claim, analyse, validate, save (FR-006 to FR-009, FR-013, FR-018; 010
 * research R3). The timeout is 1 s so the timeout case is fast.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(properties = "cooknote.analysis.timeout=1s")
@ExtendWith(OutputCaptureExtension.class)
class AnalysisWorkerIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private AnalysisAttemptRepository attempts;

    @MockitoSpyBean
    private FakeRecipeAnalyzer analyzer;

    @BeforeEach
    void drainOtherTestsWork() {
        worker.runOnce();
    }

    @Test
    void successSavesAPrivateRecipeAndRecordsTheAttempt() {
        try (ApiClient client = newUser(port, "Worker")) {
            UUID id = submit(client, "Weekday curry", "2 onions\n200g paneer", RECIPE);

            assertThat(worker.runOnce()).isGreaterThanOrEqualTo(1);

            JsonNode json = get(client, id).json();
            assertThat(json.path("status").asString()).isEqualTo("SAVED");
            assertThat(json.path("editable").asBoolean()).isFalse();
            assertThat(json.path("lockReason").asString()).isEqualTo("SAVED");
            assertThat(recipeCount(jdbc, id)).isEqualTo(1);
            Map<String, Object> recipe = jdbc.queryForMap("SELECT * FROM recipe WHERE source_submission_id = ?", id);
            assertThat(recipe.get("id").toString())
                    .isEqualTo(json.path("recipeId").asString())
                    .isEqualTo(jdbc.queryForObject(
                            "SELECT planned_recipe_id::text FROM submission WHERE id = ?", String.class, id));
            assertThat(recipe.get("name")).isEqualTo("Weekday curry");
            assertThat(recipe.get("visibility")).isEqualTo("PRIVATE");
            assertThat(recipe.get("published_at")).isNull();
            List<AttemptRow> rows = attempts.findAll(id);
            assertThat(rows).hasSize(1);
            AttemptRow attempt = rows.getFirst();
            assertThat(attempt.attemptNo()).isEqualTo(1);
            assertThat(attempt.trigger()).isEqualTo(AttemptTrigger.SUBMISSION);
            assertThat(attempt.triggeredBy()).isEqualTo(ownerOf(jdbc, id));
            assertThat(attempt.outcome()).isEqualTo(AttemptOutcome.SUCCEEDED);
            assertThat(attempt.finishedAt()).isNotNull();
            assertThat(attempt.failureCategory()).isNull();
            assertThat(jdbc.queryForObject("SELECT lease_expires_at FROM submission WHERE id = ?", Object.class, id))
                    .isNull();
        }
    }

    @Test
    void aResultThatCannotBeSavedAsARecipeFails() {
        doReturn(new AnalyzerResult.RawOutput(
                        "{\"name\":\"n\",\"classification\":\"VEG\",\"ingredients\":[],\"steps\":[\"s\"],"
                                + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null}"))
                .when(analyzer)
                .analyze(any());
        try (ApiClient client = newUser(port, "Empty")) {
            UUID id = submit(client, RECIPE);

            worker.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(recipeCount(jdbc, id)).isZero();
            AttemptRow attempt = attempts.findAll(id).getFirst();
            assertThat(attempt.outcome()).isEqualTo(AttemptOutcome.FAILED);
            assertThat(attempt.failureCategory()).isEqualTo(FailureCategory.RULE_VIOLATION);
            assertThat(attempt.failureDetail()).isEqualTo("ingredients: TOO_FEW");
        }
    }

    @Test
    void twoConcurrentClaimersClaimEachSubmissionOnce() throws Exception {
        try (ApiClient client = newUser(port, "Claimer")) {
            Set<UUID> mine = new HashSet<>();
            for (int i = 0; i < 10; i++) {
                mine.add(submit(client, "Batch " + i + ". " + RECIPE));
            }

            CountDownLatch start = new CountDownLatch(1);
            List<Claimed> claimedByA;
            List<Claimed> claimedByB;
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<List<Claimed>> a = pool.submit(() -> {
                    start.await();
                    return worker.claim(10);
                });
                Future<List<Claimed>> b = pool.submit(() -> {
                    start.await();
                    return worker.claim(10);
                });
                start.countDown();
                claimedByA = a.get(30, TimeUnit.SECONDS);
                claimedByB = b.get(30, TimeUnit.SECONDS);
            }

            List<UUID> all = new ArrayList<>();
            claimedByA.forEach(row -> all.add(row.id()));
            claimedByB.forEach(row -> all.add(row.id()));
            assertThat(all).doesNotHaveDuplicates();
            assertThat(all).containsAll(mine);
            for (UUID id : mine) {
                assertThat(status(jdbc, id)).isEqualTo("PROCESSING");
                assertThat(SubmissionTestSupport.attemptCount(jdbc, id)).isEqualTo(1);
            }

            claimedByA.forEach(worker::processClaimed);
            claimedByB.forEach(worker::processClaimed);
            mine.forEach(id -> assertThat(status(jdbc, id)).isEqualTo("SAVED"));
        }
    }

    @Test
    void staleResultIsDiscardedAndLogged(CapturedOutput output) {
        try (ApiClient client = newUser(port, "Stale")) {
            UUID id = submit(client, RECIPE);
            Claimed current = worker.claim(10).stream()
                    .filter(row -> row.id().equals(id))
                    .findFirst()
                    .orElseThrow();
            Claimed stale = new Claimed(
                    id,
                    current.ownerId(),
                    current.title(),
                    current.ingredients(),
                    current.method(),
                    current.plannedRecipeId(),
                    current.attemptNo() + 7,
                    current.trigger(),
                    null);

            worker.processClaimed(stale);

            assertThat(status(jdbc, id)).isEqualTo("PROCESSING");
            assertThat(attempts.findAll(id).getFirst().outcome()).isEqualTo(AttemptOutcome.IN_PROGRESS);
            assertThat(output.getAll()).contains("event=STALE_RESULT_DISCARDED submissionId=" + id);

            worker.processClaimed(current);
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
        }
    }

    static Stream<Arguments> failureModes() {
        return Stream.of(
                Arguments.of("empty", FailureCategory.EMPTY_RESPONSE, "ANALYSIS_FAILED"),
                Arguments.of("malformed", FailureCategory.MALFORMED_OUTPUT, "ANALYSIS_FAILED"),
                Arguments.of("wrong-format", FailureCategory.UNEXPECTED_FORMAT, "ANALYSIS_FAILED"),
                Arguments.of("missing-fields", FailureCategory.SCHEMA_VIOLATION, "ANALYSIS_FAILED"),
                Arguments.of("partial", FailureCategory.SCHEMA_VIOLATION, "ANALYSIS_FAILED"),
                Arguments.of("rule-violation", FailureCategory.RULE_VIOLATION, "ANALYSIS_FAILED"),
                Arguments.of("provider-error", FailureCategory.PROVIDER_ERROR, "ANALYSER_UNAVAILABLE"),
                Arguments.of("rate-limited", FailureCategory.RATE_LIMITED, "ANALYSER_UNAVAILABLE"),
                Arguments.of("timeout", FailureCategory.TIMEOUT, "ANALYSER_UNAVAILABLE"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failureModes")
    void eachFailureModeFailsWithItsCategory(String mode, FailureCategory category, String kind) {
        try (ApiClient client = newUser(port, "Failing")) {
            String text = RECIPE + "\n#fake:" + mode;
            UUID id = submit(client, text);

            worker.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(method(jdbc, id)).isEqualTo(text);
            assertThat(jdbc.queryForObject(
                            "SELECT last_failure_category FROM submission WHERE id = ?", String.class, id))
                    .isEqualTo(category.name());
            AttemptRow attempt = attempts.findAll(id).getFirst();
            assertThat(attempt.outcome()).isEqualTo(AttemptOutcome.FAILED);
            assertThat(attempt.failureCategory()).isEqualTo(category);
            assertThat(attempt.failureDetail()).isNotBlank();
            assertThat(attempt.finishedAt()).isNotNull();

            var response = get(client, id);
            JsonNode failure = response.json().path("failure");
            assertThat(failure.path("kind").asString()).isEqualTo(kind);
            assertThat(failure.size()).as("only the user-facing kind").isEqualTo(1);
            assertThat(response.body()).doesNotContain(category.name()).doesNotContain(attempt.failureDetail());
            assertThat(response.json().path("retry").path("retriesUsed").asInt())
                    .isZero();
        }
    }

    @Test
    void timeoutInterruptsTheAnalyzerWithinTheLimit() throws Exception {
        CountDownLatch interrupted = new CountDownLatch(1);
        doAnswer(invocation -> {
                    try {
                        Thread.sleep(60_000);
                    } catch (InterruptedException ex) {
                        interrupted.countDown();
                    }
                    return new AnalyzerResult.RawOutput("");
                })
                .when(analyzer)
                .analyze(any());
        try (ApiClient client = newUser(port, "Slow")) {
            UUID id = submit(client, RECIPE);

            long start = System.nanoTime();
            worker.runOnce();
            Duration took = Duration.ofNanos(System.nanoTime() - start);

            assertThat(took).isLessThan(Duration.ofSeconds(3));
            assertThat(interrupted.await(2, TimeUnit.SECONDS))
                    .as("analyzer thread interrupted")
                    .isTrue();
            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(attempts.findAll(id).getFirst().failureCategory()).isEqualTo(FailureCategory.TIMEOUT);
        }
    }

    @Test
    void anExceptionFromTheAnalyzerIsAProviderError() {
        doThrow(new IllegalStateException("provider exploded")).when(analyzer).analyze(any());
        try (ApiClient client = newUser(port, "Thrower")) {
            UUID id = submit(client, RECIPE);

            worker.runOnce();

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(attempts.findAll(id).getFirst().failureCategory()).isEqualTo(FailureCategory.PROVIDER_ERROR);
            assertThat(get(client, id).json().path("failure").path("kind").asString())
                    .isEqualTo("ANALYSER_UNAVAILABLE");
        }
    }
}
