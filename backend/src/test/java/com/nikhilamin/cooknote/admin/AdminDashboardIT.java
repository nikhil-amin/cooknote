package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** The four figures, measured as differences because other tests share the database (FR-010). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class AdminDashboardIT {

    private static final String DASHBOARD = "/api/v1/admin/dashboard";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AnalysisWorker worker;

    private record Figures(long users, long recipes, long pending, long failed) {}

    private static Figures read(ApiClient admin) {
        Response response = admin.get(DASHBOARD);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.header("Cache-Control")).contains("no-store");
        var json = response.json();
        assertThat(json.size()).isEqualTo(5);
        return new Figures(
                json.path("totalUsers").asLong(),
                json.path("totalRecipes").asLong(),
                json.path("pendingSubmissions").asLong(),
                json.path("failedSubmissions").asLong());
    }

    private UUID saveRecipe(ApiClient owner, String name) {
        UUID submission = SubmissionTestSupport.submit(
                owner, name, SubmissionTestSupport.INGREDIENTS, SubmissionTestSupport.RECIPE);
        AdminTestSupport.analyse(jdbc, worker, submission);
        return SubmissionTestSupport.recipeIdOf(jdbc, submission);
    }

    @Test
    void theFiguresCountUsersRecipesAndUnfinishedSubmissions() {
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Counter")) {
            UUID adminId = AdminTestSupport.accountId(jdbc, admin);
            Figures before = read(admin);

            try (ApiClient first = SubmissionTestSupport.newUser(port, "Counted");
                    ApiClient second = SubmissionTestSupport.newUser(port, "Counted")) {
                AdminTestSupport.insertAdmin(jdbc, passwordEncoder, "Uncounted");
                saveRecipe(first, "One");
                saveRecipe(first, "Two");
                UUID published = saveRecipe(second, "Three");
                assertThat(second.put("/api/v1/recipes/" + published + "/visibility", Map.of("visibility", "PUBLIC"))
                                .status())
                        .isEqualTo(200);

                AdminTestSupport.failedSubmission(first, jdbc, worker, "provider-error");
                // The worker is run only by hand in tests, so these two stay where they are put.
                SubmissionTestSupport.submit(second, SubmissionTestSupport.RECIPE);
                jdbc.update(
                        "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour'"
                                + " WHERE id = ?",
                        SubmissionTestSupport.submit(second, SubmissionTestSupport.RECIPE));

                assertThat(read(admin))
                        .isEqualTo(new Figures(
                                before.users() + 2, before.recipes() + 3, before.pending() + 2, before.failed() + 1));
            }

            // Looking at figures is not an audited action.
            assertThat(AdminTestSupport.auditEntries(jdbc, adminId)).hasSize(1);
        }
    }

    @Autowired
    private MutableClock clock;

    private void usage(Instant startedAt, String provider, String cost) {
        jdbc.update(
                "INSERT INTO analysis_usage (trigger, counts_toward_daily_limit, started_at, model,"
                        + " prompt_version, input_tokens, output_tokens, usage_estimated, input_price_per_mtok,"
                        + " output_price_per_mtok, estimated_cost_usd, provider)"
                        + " VALUES ('SUBMISSION', true, ?, 'a-model', 'p', 0, 0, false, 0, 0, ?, ?)",
                startedAt.atOffset(ZoneOffset.UTC),
                new BigDecimal(cost),
                provider);
    }

    @Test
    void theAiFiguresAreForThisUtcMonthOnly() {
        // A month of its own, years ahead, so no other test's rows are in it.
        Instant now = Instant.parse("2041-03-15T12:00:00Z");
        clock.advance(Duration.between(Instant.now(), now));
        try (ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Spending")) {
            usage(Instant.parse("2041-02-28T23:59:59Z"), "anthropic", "9.000000");
            usage(Instant.parse("2041-03-01T00:00:00Z"), "anthropic", "1.234000");
            // Every live provider counts, after a switch too.
            usage(now, "openai", "0.010000");
            usage(now, "fake", "0.000000");

            var ai = admin.get(DASHBOARD).json().path("ai");

            assertThat(ai.size()).isEqualTo(5);
            assertThat(ai.path("configured").asBoolean()).isTrue();
            assertThat(ai.path("monthSpendUsd").asString()).isEqualTo("1.24");
            assertThat(ai.path("monthBudgetUsd").asString()).isEqualTo("5.00");
            assertThat(ai.path("monthLiveAttempts").asLong()).isEqualTo(2);
            assertThat(ai.path("budgetReached").asBoolean()).isFalse();

            usage(
                    now,
                    "openai",
                    new BigDecimal("3.756").setScale(6, RoundingMode.HALF_UP).toString());
            assertThat(admin.get(DASHBOARD)
                            .json()
                            .path("ai")
                            .path("budgetReached")
                            .asBoolean())
                    .isTrue();
        } finally {
            clock.reset();
        }
    }
}
