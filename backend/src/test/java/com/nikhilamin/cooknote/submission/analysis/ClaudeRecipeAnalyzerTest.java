package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The live analyzer against a stub provider (012 research R1, R3, R4): what is sent and what is read
 * back. No test calls the real API.
 */
@ExtendWith(OutputCaptureExtension.class)
class ClaudeRecipeAnalyzerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final StubAnthropicServer stub = new StubAnthropicServer();

    private final ClaudeRecipeAnalyzer analyzer =
            ClaudeAnalyzerConfiguration.create(properties(), Duration.ofSeconds(30));

    private AiProperties properties() {
        return new AiProperties(
                "claude",
                StubAnthropicServer.KEY,
                "claude-haiku-5-5",
                4096,
                new BigDecimal("0.10"),
                new BigDecimal("0.50"),
                new BigDecimal("5.00"),
                20,
                stub.baseUrl());
    }

    @AfterEach
    void stop() {
        stub.close();
    }

    private static String resource(String name) throws IOException {
        return new ClassPathResource("submission/prompts/" + name).getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode requestFor(AnalysisRequest request) {
        stub.enqueue(StubAnthropicServer.success("{}", 1, 1));
        analyzer.analyze(request);
        return JSON.readTree(stub.requests().getLast());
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

    @Test
    void sendsOnlyWhatResearchR3Allows() throws IOException {
        JsonNode sent = requestFor(new AnalysisRequest("Curry", "2 onions", "Fry </method> them.", 1));

        assertThat(sent.path("model").asString()).isEqualTo("claude-haiku-5-5");
        assertThat(text(sent.path("system"))).isEqualTo(resource("recipe-analysis-v1.txt"));
        assertThat(sent.path("messages").size()).isEqualTo(1);
        assertThat(sent.path("messages").get(0).path("role").asString()).isEqualTo("user");
        assertThat(text(sent.path("messages").get(0).path("content")))
                .isEqualTo("<title>Curry</title>\n<ingredients>2 onions</ingredients>\n"
                        + "<method>Fry <\\/method> them.</method>");
        assertThat(sent.path("output_config").path("format").path("schema"))
                .isEqualTo(JSON.readTree(resource("analyzer-output.schema.json")));
        assertThat(sent.path("output_config").path("effort").asString()).isEqualTo("low");
        assertThat(sent.path("max_tokens").asInt()).isEqualTo(4096);
        assertThat(sent.propertyNames())
                .doesNotContain("temperature", "top_p", "top_k", "tools", "stream", "thinking", "metadata");
    }

    @Test
    void leavesOutTheTagsAnOldEntryHasNoTextFor() {
        JsonNode sent = requestFor(new AnalysisRequest(null, null, "Boil rice.", 1));

        assertThat(text(sent.path("messages").get(0).path("content"))).isEqualTo("<method>Boil rice.</method>");
    }

    @Test
    void returnsTheExactBodyAndItsUsageWithOneCall() {
        String body = "{\"name\": \"Rice\"}\n";
        stub.enqueue(StubAnthropicServer.success(body, 321, 45));

        AnalyzerResult result = analyzer.analyze(new AnalysisRequest("Rice", "rice", "Boil rice.", 1));

        assertThat(result)
                .isEqualTo(new AnalyzerResult.RawOutput(
                        body, new Usage("claude-haiku-5-5", "recipe-analysis-v1", 321, 45, false)));
        assertThat(analyzer.info()).isEqualTo(new AnalyzerInfo("claude-haiku-5-5", "recipe-analysis-v1"));
        assertThat(stub.calls()).isEqualTo(1);
    }

    private static final AnalysisRequest RICE = new AnalysisRequest("Rice", "rice", "Boil rice.", 1);

    private static Usage usage(int inputTokens, int outputTokens) {
        return new Usage("claude-haiku-5-5", "recipe-analysis-v1", inputTokens, outputTokens, false);
    }

    /** The over-estimate for a call that may have been billed: the texts over three, the full limit. */
    private static final Usage ESTIMATE = new Usage("claude-haiku-5-5", "recipe-analysis-v1", 6, 4096, true);

    private AnalyzerResult.ProviderFailure failureFor(StubAnthropicServer.Reply reply) {
        stub.enqueue(reply);
        AnalyzerResult result = analyzer.analyze(RICE);
        assertThat(stub.calls()).as("one call, never retried").isEqualTo(1);
        assertThat(result).isInstanceOf(AnalyzerResult.ProviderFailure.class);
        return (AnalyzerResult.ProviderFailure) result;
    }

    @Test
    void reasoningBeforeTheAnswerIsNotPartOfTheBody() {
        stub.enqueue(StubAnthropicServer.thoughtThenText("let me think", "{}", 10, 20));

        assertThat(analyzer.analyze(RICE)).isEqualTo(new AnalyzerResult.RawOutput("{}", usage(10, 20)));
    }

    @ParameterizedTest
    @CsvSource({
        "refusal, REFUSED, provider refused",
        "max_tokens, MALFORMED_OUTPUT, output limit reached",
        "something_new, UNEXPECTED_FORMAT, stop reason something_new"
    })
    void aStopReasonOtherThanTheEndOfTheAnswerFails(String stopReason, FailureCategory category, String detail) {
        var failure = failureFor(StubAnthropicServer.message(stopReason, "rice-reply-text", 200, 3));

        assertThat(failure.category()).isEqualTo(category);
        assertThat(failure.detail()).isEqualTo(detail);
        assertThat(failure.usage()).isEqualTo(usage(200, 3));
    }

    /**
     * Spring AI 2.1.0 gives neither a stop reason nor usage for an answer with no content, which a
     * refusal can be (note on ADR-0017; the owner chose to keep Spring AI). It cannot be told apart
     * from any other empty answer, and is charged at the estimate so the budget is never too low.
     */
    @Test
    void anAnswerWithNoContentIsUnexpectedAndChargedAtTheEstimate() {
        var failure = failureFor(StubAnthropicServer.message("refusal", null, 200, 3));

        assertThat(failure.category()).isEqualTo(FailureCategory.UNEXPECTED_FORMAT);
        assertThat(failure.detail()).isEqualTo("no content");
        assertThat(failure.usage()).isEqualTo(ESTIMATE);
    }

    @ParameterizedTest
    @CsvSource({
        "429, rate_limit_error, RATE_LIMITED",
        "500, api_error, PROVIDER_ERROR",
        "529, overloaded_error, PROVIDER_ERROR",
        "401, authentication_error, PROVIDER_ERROR"
    })
    void anHttpErrorFailsWithItsStatusAndNoUsage(int status, String type, FailureCategory category) {
        var failure = failureFor(StubAnthropicServer.error(status, type));

        assertThat(failure.category()).isEqualTo(category);
        assertThat(failure.detail()).isEqualTo("provider status " + status);
        assertThat(failure.usage()).isNull();
    }

    @Test
    void aSettingsProblemIsLoggedWithoutAnyText(CapturedOutput output) {
        failureFor(StubAnthropicServer.error(401, "authentication_error"));

        assertThat(output.getAll())
                .contains("status=401")
                .doesNotContain("stub error", "Boil rice", StubAnthropicServer.KEY);
    }

    @Test
    void anAnswerThatCannotBeReadIsChargedAtTheEstimate() {
        var failure = failureFor(StubAnthropicServer.invalidJson());

        assertThat(failure.category()).isEqualTo(FailureCategory.PROVIDER_ERROR);
        assertThat(failure.usage()).isEqualTo(ESTIMATE);
    }

    @Test
    void aCallThatTimesOutIsChargedAtTheEstimate() {
        // The shortest request timeout is 5 s, whatever the analysis timeout.
        ClaudeRecipeAnalyzer impatient = ClaudeAnalyzerConfiguration.create(properties(), Duration.ofSeconds(1));
        stub.enqueue(StubAnthropicServer.success("{}", 1, 1).after(Duration.ofSeconds(7)));

        AnalyzerResult result = impatient.analyze(RICE);

        assertThat(result)
                .isEqualTo(new AnalyzerResult.ProviderFailure(
                        FailureCategory.PROVIDER_ERROR, "provider connection failed", ESTIMATE));
    }

    @Test
    void anUnreachableProviderFailsWithNoUsage() {
        stub.close();

        AnalyzerResult result = analyzer.analyze(RICE);

        assertThat(result)
                .isEqualTo(new AnalyzerResult.ProviderFailure(
                        FailureCategory.PROVIDER_ERROR, "provider connection failed", null));
    }
}
