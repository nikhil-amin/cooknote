package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.CookNoteApplication;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.PostgresTestcontainer.ConnectionDetails;
import com.nikhilamin.cooknote.account.ApiClient;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * The real background path with the poller on (FR-006, SC-002). The application is started and
 * closed by this test, outside the cached test contexts, so its poller never runs during other
 * test classes. (A {@code @DirtiesContext} context would stop the shared container on close.)
 */
class AnalysisPollerIT {

    @Test
    void submittedTextBecomesReadyWithoutAnyManualStep() throws InterruptedException {
        ConnectionDetails db = PostgresTestcontainer.connectionDetails();
        try (ConfigurableApplicationContext app = new SpringApplicationBuilder(CookNoteApplication.class)
                        .profiles("test")
                        .run(
                                "--server.port=0",
                                "--cooknote.analysis.poller-enabled=true",
                                "--spring.datasource.url=" + db.jdbcUrl(),
                                "--spring.datasource.username=" + db.username(),
                                "--spring.datasource.password=" + db.password());
                ApiClient client = newUser(localPort(app), "Polled")) {
            UUID id = submit(client, RECIPE);

            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            String status = "PENDING_ANALYSIS";
            while (System.nanoTime() < deadline) {
                status = get(client, id).json().path("status").asString();
                if (status.equals("ANALYSIS_READY")) {
                    break;
                }
                Thread.sleep(100);
            }

            assertThat(status).isEqualTo("ANALYSIS_READY");
        }
    }

    private static int localPort(ConfigurableApplicationContext context) {
        return Integer.parseInt(context.getEnvironment().getRequiredProperty("local.server.port"));
    }
}
