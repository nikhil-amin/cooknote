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
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.recipe.RecipeService;
import com.nikhilamin.cooknote.submission.AnalysisAttemptRepository.AttemptRow;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerResult;
import com.nikhilamin.cooknote.submission.analysis.ChatModelRecipeAnalyzer;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.analysis.ScriptedRecipeAnalyzer;
import com.nikhilamin.cooknote.submission.usage.AiLimits;
import com.nikhilamin.cooknote.submission.usage.AnalysisUsageRepository;
import java.math.BigDecimal;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.JsonNode;

/**
 * Background analysis: claim, analyse, validate, save (FR-006 to FR-009, FR-013, FR-018; 010
 * research R3). The timeout is 1 s so the timeout case is fast.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(
        properties = {
            "cooknote.analysis.timeout=1s",
            // The scripted analyzer stands for a priced provider.
            "cooknote.ai.input-price-per-mtok=0.10",
            "cooknote.ai.output-price-per-mtok=0.50"
        })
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
    private ChatModelRecipeAnalyzer analyzer;

    @Autowired
    private SubmissionRepository submissions;

    @Autowired
    private AnalysisUsageRepository usages;

    @Autowired
    private AiProperties ai;

    @Autowired
    private AiLimits limits;

    @Autowired
    private SubmissionProperties properties;

    @Autowired
    private SubmissionEventLog events;

    @Autowired
    private RecipeService recipeService;

    @Autowired
    private PhotoService photoService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MutableClock clock;

    @BeforeEach
    void drainOtherTestsWork() {
        clock.reset();
        worker.runOnce();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    /** A second worker that asks the given analyzer and shares everything else. */
    private AnalysisWorker workerWith(ScriptedRecipeAnalyzer scripted) {
        return workerWith(scripted, ai);
    }

    private AnalysisWorker workerWith(ScriptedRecipeAnalyzer scripted, AiProperties priced) {
        return new AnalysisWorker(
                submissions,
                attempts,
                usages,
                priced,
                limits,
                SubmissionTestSupport.provider(scripted),
                properties,
                events,
                recipeService,
                photoService,
                transactionManager,
                clock);
    }

    private List<Map<String, Object>> usageRows(UUID id) {
        return jdbc.queryForList("SELECT * FROM analysis_usage WHERE submission_id = ? ORDER BY attempt_no", id);
    }

    private static BigDecimal decimal(Object value) {
        return (BigDecimal) value;
    }

    @Test
    void anAttemptRecordsWhatWasUsedAtTheConfiguredPrices() {
        try (ApiClient client = newUser(port, "Recorded")) {
            UUID id = submit(client, RECIPE);

            worker.runOnce();

            assertThat(usageRows(id)).singleElement().satisfies(row -> {
                assertThat(row.get("user_id")).isEqualTo(ownerOf(jdbc, id));
                assertThat(row.get("trigger")).isEqualTo("SUBMISSION");
                assertThat(row.get("counts_toward_daily_limit")).isEqualTo(true);
                assertThat(row.get("provider")).isEqualTo("openai");
                assertThat(row.get("model")).isEqualTo("simulated");
                assertThat(row.get("prompt_version")).isEqualTo("recipe-analysis-v1");
                assertThat(row.get("finished_at")).isNotNull();
                assertThat(row.get("usage_estimated")).isEqualTo(false);
                assertThat(decimal(row.get("input_price_per_mtok"))).isEqualByComparingTo(ai.inputPricePerMtok());
                assertThat(decimal(row.get("output_price_per_mtok"))).isEqualByComparingTo(ai.outputPricePerMtok());
                assertThat(decimal(row.get("estimated_cost_usd"))).isPositive();
            });
        }
    }

    @Test
    void usageTakesTheAnalyzersTokensAndTheCurrentPrices() {
        ScriptedRecipeAnalyzer scripted = new ScriptedRecipeAnalyzer();
        scripted.then(request -> scripted.failure(FailureCategory.REFUSED, 1_000, 2_000));
        scripted.then(request -> scripted.failure(FailureCategory.RATE_LIMITED, 0, 0));
        AnalysisWorker second = workerWith(scripted);
        try (ApiClient client = newUser(port, "Priced")) {
            UUID id = submit(client, RECIPE);

            second.runOnce();
            clock.advance(Duration.ofSeconds(61));
            assertThat(client.post("/api/v1/submissions/" + id + "/retry", null).status())
                    .isEqualTo(202);
            second.runOnce();

            assertThat(scripted.calls()).isEqualTo(2);
            List<Map<String, Object>> rows = usageRows(id);
            assertThat(rows).hasSize(2);
            Map<String, Object> first = rows.getFirst();
            assertThat(first.get("model")).isEqualTo("test-model");
            assertThat(first.get("prompt_version")).isEqualTo("test-prompt");
            assertThat(first.get("input_tokens")).isEqualTo(1_000);
            assertThat(first.get("output_tokens")).isEqualTo(2_000);
            assertThat(decimal(first.get("input_price_per_mtok"))).isEqualByComparingTo(ai.inputPricePerMtok());
            assertThat(decimal(first.get("output_price_per_mtok"))).isEqualByComparingTo(ai.outputPricePerMtok());
            assertThat(decimal(first.get("estimated_cost_usd"))).isEqualByComparingTo("0.001100");
            assertThat(rows.get(1).get("trigger")).isEqualTo("OWNER_RETRY");
            assertThat(rows.get(1).get("counts_toward_daily_limit")).isEqualTo(true);
        } finally {
            second.destroy();
        }
    }

    @Test
    void aPriceChangeLeavesEarlierRowsAsTheyWere() {
        AiProperties dearer = new AiProperties(
                ai.provider(),
                null,
                null,
                ai.maxOutputTokens(),
                new BigDecimal("1.00"),
                new BigDecimal("2.00"),
                ai.monthlyBudgetUsd(),
                ai.dailyAttemptsPerUser(),
                null,
                ai.connection());
        ScriptedRecipeAnalyzer scripted = new ScriptedRecipeAnalyzer();
        scripted.then(request -> scripted.failure(FailureCategory.REFUSED, 1_000, 1_000));
        scripted.then(request -> scripted.failure(FailureCategory.REFUSED, 1_000, 1_000));
        AnalysisWorker before = workerWith(scripted);
        AnalysisWorker after = workerWith(scripted, dearer);
        try (ApiClient client = newUser(port, "Repriced")) {
            UUID first = submit(client, RECIPE);
            before.runOnce();
            UUID second = submit(client, RECIPE);
            after.runOnce();

            assertThat(decimal(usageRows(first).getFirst().get("estimated_cost_usd")))
                    .isEqualByComparingTo("0.000600");
            assertThat(decimal(usageRows(second).getFirst().get("estimated_cost_usd")))
                    .isEqualByComparingTo("0.003000");
            assertThat(decimal(usageRows(first).getFirst().get("input_price_per_mtok")))
                    .isEqualByComparingTo("0.10");
        } finally {
            before.destroy();
            after.destroy();
        }
    }

    @ParameterizedTest
    @EnumSource(
            value = FailureCategory.class,
            names = {"REFUSED", "MALFORMED_OUTPUT", "UNEXPECTED_FORMAT"})
    void theAnalyzersOwnCategoriesAreKept(FailureCategory category) {
        ScriptedRecipeAnalyzer scripted = new ScriptedRecipeAnalyzer();
        scripted.then(request -> scripted.failure(category, 10, 10));
        AnalysisWorker second = workerWith(scripted);
        try (ApiClient client = newUser(port, "Kept")) {
            UUID id = submit(client, RECIPE);

            second.runOnce();

            assertThat(attempts.findAll(id).getFirst().failureCategory()).isEqualTo(category);
        } finally {
            second.destroy();
        }
    }

    @Test
    void aTimeoutRecordsAnEstimate() {
        ScriptedRecipeAnalyzer scripted = new ScriptedRecipeAnalyzer();
        scripted.then(request -> {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return scripted.failure(FailureCategory.PROVIDER_ERROR, 0, 0);
        });
        AnalysisWorker second = workerWith(scripted);
        try (ApiClient client = newUser(port, "Estimated")) {
            UUID id = submit(client, "Curry 🍅", "2 onions", RECIPE);
            String all = "Curry 🍅" + "2 onions" + RECIPE;
            int expected = Math.ceilDiv(all.codePointCount(0, all.length()), 3);

            second.runOnce();

            assertThat(usageRows(id)).singleElement().satisfies(row -> {
                assertThat(row.get("usage_estimated")).isEqualTo(true);
                assertThat(row.get("input_tokens")).isEqualTo(expected);
                assertThat(row.get("output_tokens")).isEqualTo(ai.maxOutputTokens());
                assertThat(decimal(row.get("estimated_cost_usd"))).isPositive();
            });
        } finally {
            second.destroy();
        }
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
                                + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null}",
                        null))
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
                Arguments.of("empty", FailureCategory.UNEXPECTED_FORMAT, "ANALYSIS_FAILED"),
                Arguments.of("malformed", FailureCategory.MALFORMED_OUTPUT, "ANALYSIS_FAILED"),
                Arguments.of("wrong-format", FailureCategory.UNEXPECTED_FORMAT, "ANALYSIS_FAILED"),
                Arguments.of("missing-fields", FailureCategory.SCHEMA_VIOLATION, "ANALYSIS_FAILED"),
                Arguments.of("partial", FailureCategory.MALFORMED_OUTPUT, "ANALYSIS_FAILED"),
                Arguments.of("rule-violation", FailureCategory.RULE_VIOLATION, "ANALYSIS_FAILED"),
                Arguments.of("provider-error", FailureCategory.PROVIDER_ERROR, "ANALYSER_UNAVAILABLE"),
                Arguments.of("rate-limited", FailureCategory.RATE_LIMITED, "ANALYSER_UNAVAILABLE"),
                Arguments.of("timeout", FailureCategory.TIMEOUT, "ANALYSER_UNAVAILABLE"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failureModes")
    void eachFailureModeFailsWithItsCategory(String mode, FailureCategory category, String kind) {
        try (ApiClient client = newUser(port, "Failing")) {
            String text = RECIPE + "\n#sim:" + mode;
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
                    return new AnalyzerResult.RawOutput("", null);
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
