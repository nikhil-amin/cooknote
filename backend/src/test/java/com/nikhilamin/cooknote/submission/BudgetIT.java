package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.ownerOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.sameUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import com.nikhilamin.cooknote.photo.PhotoService;
import com.nikhilamin.cooknote.recipe.RecipeService;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import com.nikhilamin.cooknote.submission.analysis.ScriptedRecipeAnalyzer;
import com.nikhilamin.cooknote.submission.usage.AiLimits;
import com.nikhilamin.cooknote.submission.usage.AnalysisUsageRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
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
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The monthly budget (012 FR-013, FR-013a, research R8), set to a fraction of a cent. Each test
 * moves the clock to a month of its own, years ahead, so only its own spending counts.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
@TestPropertySource(
        properties = {
            "cooknote.ai.monthly-budget-usd=0.002",
            // The scripted analyzer stands for a priced provider.
            "cooknote.ai.input-price-per-mtok=0.10",
            "cooknote.ai.output-price-per-mtok=0.50"
        })
class BudgetIT {

    private static final AtomicInteger MONTHS = new AtomicInteger();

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

    @Autowired
    private SubmissionRepository submissions;

    @Autowired
    private AnalysisAttemptRepository attempts;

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
    private RecipeAnalyzer configured;

    private final ScriptedRecipeAnalyzer scripted = new ScriptedRecipeAnalyzer();
    private final List<AnalysisWorker> built = new ArrayList<>();

    @BeforeEach
    void startAQuietMonth() {
        clock.reset();
        worker.runOnce();
        Instant start = Instant.now()
                .atZone(ZoneOffset.UTC)
                .plusMonths(120L + 3L * MONTHS.incrementAndGet())
                .withDayOfMonth(10)
                .toInstant();
        clock.advance(Duration.between(Instant.now(), start));
    }

    @AfterEach
    void stop() {
        built.forEach(AnalysisWorker::destroy);
        clock.reset();
    }

    private AnalysisWorker workerWith(RecipeAnalyzer analyzer, AiLimits aiLimits) {
        AnalysisWorker second = new AnalysisWorker(
                submissions,
                attempts,
                usages,
                ai,
                aiLimits,
                SubmissionTestSupport.provider(analyzer),
                properties,
                events,
                recipeService,
                photoService,
                transactionManager,
                clock);
        built.add(second);
        return second;
    }

    /** One paid attempt that costs more than the whole budget. */
    private UUID spendTheBudget(ApiClient client) {
        scripted.then(request -> scripted.failure(FailureCategory.PROVIDER_ERROR, 10_000, 10_000));
        UUID id = submit(client, RECIPE);
        workerWith(scripted, limits).runOnce();
        return id;
    }

    private int retryCount(UUID id) {
        return jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id);
    }

    private Instant firstOfNextMonth() {
        return clock.instant()
                .atZone(ZoneOffset.UTC)
                .with(TemporalAdjusters.firstDayOfNextMonth())
                .toLocalDate()
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
    }

    @Test
    void onceSpentNothingMoreIsSentUntilNextMonth() {
        try (ApiClient client = newUser(port, "Spender")) {
            UUID paid = spendTheBudget(client);
            int calls = scripted.calls();

            UUID blocked = submit(client, RECIPE);
            workerWith(scripted, limits).runOnce();

            assertThat(scripted.calls()).isEqualTo(calls);
            assertThat(status(jdbc, blocked)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject(
                            "SELECT failure_category FROM analysis_attempt WHERE submission_id = ?",
                            String.class,
                            blocked))
                    .isEqualTo("BUDGET_REACHED");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM analysis_usage WHERE submission_id = ?", Integer.class, blocked))
                    .isZero();
            var json = get(client, blocked).json();
            assertThat(json.path("failure").path("kind").asString()).isEqualTo("ANALYSER_UNAVAILABLE");
            assertThat(json.path("retry").path("blockedBy").asString()).isEqualTo("BUDGET");

            Instant resumesAt = firstOfNextMonth();
            Response refused = client.post("/api/v1/submissions/" + paid + "/retry", null);
            assertThat(refused.status()).as(refused.body()).isEqualTo(503);
            assertThat(refused.code()).isEqualTo("ANALYSIS_PAUSED");
            assertThat(Instant.parse(refused.json().path("resumesAt").asString()))
                    .isEqualTo(resumesAt);
            assertThat(refused.header("Retry-After")).isPresent();
            assertThat(attemptCount(jdbc, paid)).isEqualTo(1);
            assertThat(retryCount(paid)).isZero();

            UUID owner = ownerOf(jdbc, blocked);
            clock.advance(Duration.between(clock.instant(), resumesAt).plusSeconds(1));
            try (ApiClient again = sameUser(port, jdbc, owner)) {
                assertThat(again.post("/api/v1/submissions/" + blocked + "/retry", null)
                                .status())
                        .isEqualTo(202);
            }
            worker.runOnce();
            assertThat(status(jdbc, blocked)).isEqualTo("SAVED");
        }
    }

    @Test
    void anAdministratorIsRefusedTooAndTheRefusalIsAudited() {
        try (ApiClient client = newUser(port, "Unlucky");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Paused")) {
            UUID id = spendTheBudget(client);

            Response refused = admin.post("/api/v1/admin/submissions/" + id + "/retry", null);

            assertThat(refused.status()).as(refused.body()).isEqualTo(503);
            assertThat(refused.code()).isEqualTo("ANALYSIS_PAUSED");
            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(AdminTestSupport.auditEntriesFor(jdbc, id))
                    .singleElement()
                    .satisfies(entry -> assertThat(entry.toString()).contains("RETRY_REQUESTED", "ANALYSIS_PAUSED"));
        }
    }

    @Test
    void aBudgetOfZeroStopsAnalysis() {
        AiProperties nothing = new AiProperties(
                "openai",
                null,
                null,
                ai.maxOutputTokens(),
                ai.inputPricePerMtok(),
                ai.outputPricePerMtok(),
                BigDecimal.ZERO,
                ai.dailyAttemptsPerUser(),
                null,
                ai.connection());
        try (ApiClient client = newUser(port, "Frozen")) {
            UUID id = submit(client, RECIPE);

            workerWith(configured, new AiLimits(usages, nothing, clock)).runOnce();

            assertThat(status(jdbc, id)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject(
                            "SELECT last_failure_category FROM submission WHERE id = ?", String.class, id))
                    .isEqualTo("BUDGET_REACHED");
        }
    }

    @Test
    void withPricesOfZeroNoAmountOfUseReachesTheBudget() {
        AiProperties free = new AiProperties(
                "openai",
                null,
                null,
                ai.maxOutputTokens(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                ai.monthlyBudgetUsd(),
                ai.dailyAttemptsPerUser(),
                null,
                ai.connection());
        scripted.then(request -> scripted.failure(FailureCategory.PROVIDER_ERROR, 100_000_000, 100_000_000));
        AnalysisWorker unpriced = new AnalysisWorker(
                submissions,
                attempts,
                usages,
                free,
                limits,
                SubmissionTestSupport.provider(scripted),
                properties,
                events,
                recipeService,
                photoService,
                transactionManager,
                clock);
        built.add(unpriced);
        try (ApiClient client = newUser(port, "Unpriced")) {
            UUID id = submit(client, RECIPE);

            unpriced.runOnce();

            assertThat(jdbc.queryForObject(
                            "SELECT estimated_cost_usd FROM analysis_usage WHERE submission_id = ?",
                            BigDecimal.class,
                            id))
                    .isEqualByComparingTo(BigDecimal.ZERO);
            assertThat(limits.budgetState().reached()).isFalse();
        }
    }

    @Test
    void attemptsAlreadyClaimedStillFinish() {
        try (ApiClient client = newUser(port, "InFlight")) {
            UUID id = submit(client, RECIPE);
            Claimed claimed = worker.claim(10).stream()
                    .filter(row -> row.id().equals(id))
                    .findFirst()
                    .orElseThrow();
            spendTheBudget(client);

            worker.processClaimed(claimed);

            assertThat(status(jdbc, id)).isEqualTo("SAVED");
        }
    }
}
