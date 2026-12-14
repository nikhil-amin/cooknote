package com.nikhilamin.cooknote.submission.usage;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import com.nikhilamin.cooknote.submission.analysis.StubAnthropicServer;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Usage rows outlive what they were for and hold no text (012 FR-016, research R7, R9). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
@ExtendWith(OutputCaptureExtension.class)
class AnalysisUsageIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT * FROM analysis_usage WHERE id = ?", id);
    }

    @Test
    void deletingTheRecipeAndTheAccountKeepsTheSpend() {
        try (ApiClient client = SubmissionTestSupport.newUser(port, "Leaver")) {
            UUID id = SubmissionTestSupport.submit(client, RECIPE);
            worker.runOnce();
            long usage = jdbc.queryForObject("SELECT id FROM analysis_usage WHERE submission_id = ?", Long.class, id);
            // As a paid attempt would have left it, at the price of that day.
            jdbc.update(
                    "UPDATE analysis_usage SET estimated_cost_usd = 0.001234, input_price_per_mtok = 0.3 WHERE id = ?",
                    usage);

            assertThat(client.delete("/api/v1/recipes/" + SubmissionTestSupport.recipeIdOf(jdbc, id))
                            .status())
                    .isEqualTo(204);

            assertThat(row(usage).get("submission_id")).isNull();
            assertThat(row(usage).get("attempt_no")).isNull();
            assertThat(row(usage).get("user_id")).isNotNull();

            assertThat(client.post("/api/v1/account/deletion", Map.of("password", SubmissionTestSupport.PASSWORD))
                            .status())
                    .isEqualTo(204);

            assertThat(row(usage).get("user_id")).isNull();
            assertThat((BigDecimal) row(usage).get("estimated_cost_usd")).isEqualByComparingTo("0.001234");
            assertThat((BigDecimal) row(usage).get("input_price_per_mtok")).isEqualByComparingTo("0.3");
        }
    }

    @Test
    void aLiveAnalysisLogsNeitherTheTextsNorTheAnswer(CapturedOutput output) {
        try (StubAnthropicServer stub = new StubAnthropicServer();
                ConfigurableApplicationContext app = stub.startApplication();
                ApiClient client = SubmissionTestSupport.newUser(
                        Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port")), "Quiet")) {
            stub.enqueue(StubAnthropicServer.success(
                    "{\"name\":\"n\",\"classification\":\"VEG\",\"ingredients\":[{\"name\":\"answer-marker-rice\","
                            + "\"quantity\":null,\"unit\":null}],\"steps\":[\"Boil.\"],"
                            + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null}",
                    100,
                    50));
            UUID id =
                    SubmissionTestSupport.submit(client, "title-marker", "ingredients-marker", "method-marker: boil.");

            app.getBean(AnalysisWorker.class).runOnce();

            assertThat(SubmissionTestSupport.status(app.getBean(JdbcTemplate.class), id))
                    .isEqualTo("SAVED");
            assertThat(output.getAll())
                    .doesNotContain("title-marker", "ingredients-marker", "method-marker", "answer-marker");
        }
    }
}
