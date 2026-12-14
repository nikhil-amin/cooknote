package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.submission.analysis.StubProvider.Kind;
import com.nikhilamin.cooknote.submission.analysis.eval.EvaluationContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The live analyzer against both included provider kinds, each built by Spring AI's own
 * auto-configuration from {@code .env}-style settings only (013 research R3 to R7). No test calls a
 * real API.
 */
@ExtendWith(OutputCaptureExtension.class)
class ChatModelRecipeAnalyzerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final AnalysisRequest RICE = new AnalysisRequest("Rice", "rice", "Boil rice.", 1);
    private static final AnalysisRequest CURRY = new AnalysisRequest("Curry", "2 onions", "Fry </method> them.", 1);
    private static final String TAGGED =
            "<title>Curry</title>\n<ingredients>2 onions</ingredients>\n" + "<method>Fry <\\/method> them.</method>";

    private StubProvider stub;
    private ConfigurableApplicationContext context;

    private RecipeAnalyzer start(Kind kind, String... extra) {
        stub = kind.start();
        List<String> settings = new ArrayList<>(stub.settings());
        settings.addAll(List.of(extra));
        context = EvaluationContext.start("test", settings.toArray(String[]::new));
        return context.getBean(RecipeAnalyzer.class);
    }

    @AfterEach
    void stop() {
        if (context != null) {
            context.close();
        }
        if (stub != null) {
            stub.close();
        }
    }

    private static String resource(String name) throws IOException {
        return new ClassPathResource("submission/prompts/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    /** The text of a string value, or of its text blocks. */
    private static String text(JsonNode content) {
        if (content.isString()) {
            return content.asString();
        }
        StringBuilder text = new StringBuilder();
        content.forEach(block -> text.append(block.path("text").asString()));
        return text.toString();
    }

    private JsonNode requestFor(RecipeAnalyzer analyzer) {
        stub.success("{}", 1, 1);
        analyzer.analyze(CURRY);
        return JSON.readTree(stub.lastRequest());
    }

    @Test
    void sendsAnOpenAiCompatibleServiceOnlyThePromptTheTextsAndTheSchema() throws IOException {
        JsonNode sent = requestFor(start(Kind.OPENAI));

        assertThat(sent.path("model").asString()).isEqualTo("configured-model");
        assertThat(sent.path("messages").size()).isEqualTo(2);
        assertThat(sent.path("messages").get(0).path("role").asString()).isEqualTo("system");
        assertThat(text(sent.path("messages").get(0).path("content"))).isEqualTo(resource("recipe-analysis-v1.txt"));
        assertThat(sent.path("messages").get(1).path("role").asString()).isEqualTo("user");
        assertThat(text(sent.path("messages").get(1).path("content"))).isEqualTo(TAGGED);
        assertThat(sent.path("response_format").path("json_schema").path("schema"))
                .isEqualTo(JSON.readTree(resource("analyzer-output.schema.json")));
        assertThat(sent.propertyNames())
                .doesNotContain("temperature", "top_p", "tools", "stream", "max_tokens", "reasoning_effort", "user");
    }

    @Test
    void sendsAnthropicOnlyThePromptTheTextsAndTheSchema() throws IOException {
        JsonNode sent = requestFor(start(Kind.ANTHROPIC));

        assertThat(sent.path("model").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(text(sent.path("system"))).isEqualTo(resource("recipe-analysis-v1.txt"));
        assertThat(sent.path("messages").size()).isEqualTo(1);
        assertThat(text(sent.path("messages").get(0).path("content"))).isEqualTo(TAGGED);
        assertThat(sent.path("output_config").path("format").path("schema"))
                .isEqualTo(JSON.readTree(resource("analyzer-output.schema.json")));
        assertThat(sent.path("output_config").has("effort")).isFalse();
        assertThat(sent.path("max_tokens").asInt()).isEqualTo(4096);
        assertThat(sent.propertyNames())
                .doesNotContain("temperature", "top_p", "top_k", "tools", "stream", "thinking", "metadata");
    }

    @ParameterizedTest
    @EnumSource
    void theNativeSchemaCanBeTurnedOff(Kind kind) {
        JsonNode sent = requestFor(start(kind, "--cooknote.ai.native-schema=false"));

        assertThat(sent.has("response_format")).isFalse();
        assertThat(sent.has("output_config")).isFalse();
    }

    @ParameterizedTest
    @EnumSource
    void leavesOutTheTagsAnOldEntryHasNoTextFor(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        stub.success("{}", 1, 1);

        analyzer.analyze(new AnalysisRequest(null, null, "Boil rice.", 1));

        assertThat(stub.lastRequest())
                .contains("<method>Boil rice.</method>")
                .doesNotContain("</title>\\n", "</ingredients>\\n");
    }

    @ParameterizedTest
    @EnumSource
    void returnsTheExactAnswerAndItsUsageWithOneCall(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        String body = "{\"name\": \"Rice\"}\n";
        stub.success(body, 321, 45);

        AnalyzerResult result = analyzer.analyze(RICE);

        assertThat(result)
                .isEqualTo(new AnalyzerResult.RawOutput(
                        body, new Usage(stub.servedModel(), "recipe-analysis-v1", 321, 45, false)));
        assertThat(analyzer.info().provider()).isEqualTo(stub.id());
        assertThat(stub.calls()).isEqualTo(1);
    }

    private AnalyzerResult.ProviderFailure failureFrom(RecipeAnalyzer analyzer) {
        AnalyzerResult result = analyzer.analyze(RICE);
        assertThat(stub.calls()).as("one call, never retried").isEqualTo(1);
        assertThat(result).isInstanceOf(AnalyzerResult.ProviderFailure.class);
        return (AnalyzerResult.ProviderFailure) result;
    }

    @ParameterizedTest
    @CsvSource({
        "OPENAI, 429, RATE_LIMITED",
        "OPENAI, 500, PROVIDER_ERROR",
        "OPENAI, 400, PROVIDER_ERROR",
        "OPENAI, 401, PROVIDER_ERROR",
        "ANTHROPIC, 429, RATE_LIMITED",
        "ANTHROPIC, 500, PROVIDER_ERROR",
        "ANTHROPIC, 400, PROVIDER_ERROR",
        "ANTHROPIC, 529, PROVIDER_ERROR"
    })
    void anHttpErrorFailsWithItsStatusAndNoUsage(Kind kind, int status, FailureCategory category) {
        RecipeAnalyzer analyzer = start(kind);
        stub.error(status);

        var failure = failureFrom(analyzer);

        assertThat(failure.category()).isEqualTo(category);
        assertThat(failure.detail()).isEqualTo("provider status " + status);
        assertThat(failure.usage()).isNull();
    }

    @ParameterizedTest
    @EnumSource
    void aSettingsProblemIsLoggedWithoutAnyTextOrKey(Kind kind, CapturedOutput output) {
        RecipeAnalyzer analyzer = start(kind);
        stub.error(400);

        failureFrom(analyzer);

        assertThat(output.getAll())
                .contains("status=400")
                .doesNotContain("stub error", "Boil rice", StubOpenAiServer.KEY, StubAnthropicServer.KEY);
    }

    @ParameterizedTest
    @EnumSource
    void aCutOffAnswerAndARefusalFail(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        stub.truncated(200, 3);
        assertThat(failureFrom(analyzer).category()).isEqualTo(FailureCategory.MALFORMED_OUTPUT);

        stub.reset();
        stub.refused(200, 3);
        var refused = failureFrom(analyzer);
        assertThat(refused.category()).isEqualTo(FailureCategory.REFUSED);
        assertThat(refused.usage()).isEqualTo(new Usage(stub.servedModel(), "recipe-analysis-v1", 200, 3, false));
    }

    @ParameterizedTest
    @EnumSource
    void anAnswerThatIsNotARecipeIsLeftToTheValidator(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        stub.success("{\"name\": ", 1, 1);

        var raw = (AnalyzerResult.RawOutput) analyzer.analyze(RICE);

        assertThat(DraftValidator.validate(raw.body())).isInstanceOf(DraftValidator.Result.Invalid.class);
    }

    @ParameterizedTest
    @EnumSource
    void anEnvelopeThatCannotBeReadIsChargedAtTheEstimate(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        stub.unreadable();

        var failure = failureFrom(analyzer);

        assertThat(failure.category()).isEqualTo(FailureCategory.PROVIDER_ERROR);
        assertThat(failure.usage().estimated()).isTrue();
    }

    @ParameterizedTest
    @EnumSource
    void aCallThatTimesOutIsChargedAtTheEstimate(Kind kind) {
        // The shortest provider timeout is 5 s, whatever the analysis timeout.
        RecipeAnalyzer analyzer = start(kind, "--cooknote.analysis.timeout=1s");
        stub.slow("{}", Duration.ofSeconds(7));

        var failure = failureFrom(analyzer);

        assertThat(failure.category()).isEqualTo(FailureCategory.PROVIDER_ERROR);
        assertThat(failure.usage().estimated()).isTrue();
    }

    @ParameterizedTest
    @EnumSource
    void anUnreachableProviderFailsWithNoUsage(Kind kind) {
        RecipeAnalyzer analyzer = start(kind);
        stub.close();

        assertThat(analyzer.analyze(RICE))
                .isEqualTo(new AnalyzerResult.ProviderFailure(
                        FailureCategory.PROVIDER_ERROR, "provider connection failed", null));
    }

    @Test
    void aReplyWithoutUsageOrChoicesIsEstimated() {
        try (StubOpenAiServer server = new StubOpenAiServer();
                ConfigurableApplicationContext app = EvaluationContext.start(
                        "test",
                        "--spring.ai.model.chat=openai",
                        "--COOKNOTE_AI_MODEL=configured-model",
                        "--COOKNOTE_AI_BASE_URL=" + server.baseUrl(),
                        "--COOKNOTE_AI_API_KEY=" + StubOpenAiServer.KEY)) {
            RecipeAnalyzer analyzer = app.getBean(RecipeAnalyzer.class);
            server.enqueue(StubOpenAiServer.withoutUsage("{}"));
            server.enqueue(StubOpenAiServer.withoutChoices());

            var raw = (AnalyzerResult.RawOutput) analyzer.analyze(RICE);
            var empty = (AnalyzerResult.ProviderFailure) analyzer.analyze(RICE);

            assertThat(raw.usage().estimated()).isTrue();
            assertThat(raw.usage().inputTokens()).isEqualTo(6);
            assertThat(empty.category()).isEqualTo(FailureCategory.UNEXPECTED_FORMAT);
            assertThat(empty.usage().estimated()).isTrue();
            assertThat(server.requests()).hasSize(2).allSatisfy(request -> {
                assertThat(request.path()).isEqualTo("/v1/chat/completions");
                assertThat(request.authorized()).isTrue();
            });
        }
    }
}
