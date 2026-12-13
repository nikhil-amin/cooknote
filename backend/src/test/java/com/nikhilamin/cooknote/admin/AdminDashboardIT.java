package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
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
@Import(PostgresTestcontainer.class)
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
        assertThat(json.size()).isEqualTo(4);
        return new Figures(
                json.path("totalUsers").asLong(),
                json.path("totalRecipes").asLong(),
                json.path("pendingSubmissions").asLong(),
                json.path("failedSubmissions").asLong());
    }

    private UUID saveRecipe(ApiClient owner, String name) {
        UUID submission = SubmissionTestSupport.submit(owner, SubmissionTestSupport.RECIPE);
        AdminTestSupport.analyse(jdbc, worker, submission);
        Response saved =
                owner.post("/api/v1/submissions/" + submission + "/recipe", SubmissionTestSupport.saveBody(name));
        assertThat(saved.status()).as(saved.body()).isEqualTo(201);
        return UUID.fromString(saved.json().path("recipeId").asString());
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
                // Ready for review: counted by neither submission figure.
                AdminTestSupport.analyse(
                        jdbc, worker, SubmissionTestSupport.submit(first, SubmissionTestSupport.RECIPE));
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
}
