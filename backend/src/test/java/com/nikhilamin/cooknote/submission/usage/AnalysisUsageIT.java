package com.nikhilamin.cooknote.submission.usage;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import com.nikhilamin.cooknote.submission.analysis.StubAnthropicServer;
import com.nikhilamin.cooknote.submission.analysis.StubOpenAiServer;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

    @ParameterizedTest
    @CsvSource({"1.00, 2.00, true, 0.005000, false", "'', '', true, 0.000000, false", "1.00, 2.00, false, , true"})
    void anOpenAiCompatibleAttemptRecordsItsProviderTokensAndCost(
            String inputPrice, String outputPrice, boolean reportsUsage, BigDecimal cost, boolean estimated) {
        String recipe = "{\"name\":\"n\",\"classification\":\"VEG\",\"ingredients\":[{\"name\":\"rice\","
                + "\"quantity\":null,\"unit\":null}],\"steps\":[\"Boil.\"],"
                + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null}";
        try (StubOpenAiServer stub = new StubOpenAiServer();
                ConfigurableApplicationContext app = StubAnthropicServer.startApplication(List.of(
                        "--spring.ai.model.chat=openai",
                        "--COOKNOTE_AI_MODEL=configured-model",
                        "--COOKNOTE_AI_BASE_URL=" + stub.baseUrl(),
                        "--COOKNOTE_AI_API_KEY=" + StubOpenAiServer.KEY,
                        "--cooknote.ai.input-price-per-mtok=" + inputPrice,
                        "--cooknote.ai.output-price-per-mtok=" + outputPrice));
                ApiClient client = SubmissionTestSupport.newUser(
                        Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port")), "Priced")) {
            var live = app.getBean(JdbcTemplate.class);
            var liveWorker = app.getBean(AnalysisWorker.class);
            liveWorker.runOnce();
            stub.reset();
            stub.enqueue(
                    reportsUsage
                            ? StubOpenAiServer.success(recipe, 1_000, 2_000)
                            : StubOpenAiServer.withoutUsage(recipe));
            UUID id = SubmissionTestSupport.submit(client, "Rice", "rice", "Boil rice.");

            liveWorker.runOnce();

            Map<String, Object> usage = live.queryForMap("SELECT * FROM analysis_usage WHERE submission_id = ?", id);
            assertThat(usage.get("provider")).isEqualTo("openai");
            assertThat(usage.get("model")).isEqualTo("served-model");
            assertThat(usage.get("usage_estimated")).isEqualTo(estimated);
            if (estimated) {
                assertThat(usage.get("input_tokens")).isEqualTo(6);
                assertThat(usage.get("output_tokens")).isEqualTo(4096);
            } else {
                assertThat((BigDecimal) usage.get("estimated_cost_usd")).isEqualByComparingTo(cost);
            }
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
