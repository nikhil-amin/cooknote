package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.ConnectException;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.RestClientResponseException;

/**
 * What a provider CookNote has never heard of can do, through the common Spring AI types only (013
 * research R6, R7). Public, so that the exception below is reachable as a provider's would be.
 */
public class ProviderFailuresTest {

    /** Shaped like a provider SDK's service exception. */
    public static class ServiceException extends RuntimeException {
        private final int status;

        public ServiceException(int status) {
            super("error body quoting the recipe: boil-marker");
            this.status = status;
        }

        public int statusCode() {
            return status;
        }
    }

    private static final AnalysisRequest RICE = new AnalysisRequest("Rice", "rice", "Boil rice.", 1);
    private static final Usage ESTIMATE = new Usage("a-model", "recipe-analysis-v1", 6, 4096, true);
    private static final Usage USED = new Usage("served", "recipe-analysis-v1", 10, 20, false);

    private final ChatModel chatModel = mock(ChatModel.class);

    private final ChatModelRecipeAnalyzer analyzer = new ChatModelRecipeAnalyzer(
            chatModel,
            new AiProperties(
                    "test-provider",
                    null,
                    true,
                    4096,
                    null,
                    null,
                    BigDecimal.ONE,
                    1,
                    null,
                    new AiProperties.Connection("a-model", null, null)));

    private AnalyzerResult analyze() {
        return analyzer.analyze(RICE);
    }

    private static RuntimeException wrappedTwice(Throwable cause) {
        return new IllegalStateException("outer", new RuntimeException("inner", cause));
    }

    private void throwing(RuntimeException thrown) {
        reset(chatModel);
        when(chatModel.call(any(Prompt.class))).thenThrow(thrown);
    }

    private static AnalyzerResult failure(FailureCategory category, String detail, Usage usage) {
        return new AnalyzerResult.ProviderFailure(category, detail, usage);
    }

    @ParameterizedTest
    @CsvSource({"429, RATE_LIMITED", "500, PROVIDER_ERROR", "401, PROVIDER_ERROR"})
    void anHttpStatusIsFoundWhereverItIs(int status, FailureCategory category) {
        throwing(wrappedTwice(new ServiceException(status)));

        assertThat(analyze()).isEqualTo(failure(category, "provider status " + status, null));
    }

    @Test
    void springsOwnHttpErrorsHaveAStatusToo() {
        throwing(new RestClientResponseException("m", 503, "Unavailable", null, null, null));

        assertThat(analyze()).isEqualTo(failure(FailureCategory.PROVIDER_ERROR, "provider status 503", null));
    }

    static Stream<RuntimeException> mayHaveBeenBilled() {
        return Stream.of(
                new TransientAiException("boil-marker"),
                new NonTransientAiException("boil-marker", new IOException("closed")),
                new UnsupportedOperationException("boil-marker"));
    }

    @ParameterizedTest
    @MethodSource("mayHaveBeenBilled")
    void anythingElseIsAProviderErrorChargedAtTheEstimate(RuntimeException thrown) {
        throwing(thrown);

        assertThat(analyze())
                .isEqualTo(failure(
                        FailureCategory.PROVIDER_ERROR,
                        "analyzer error " + thrown.getClass().getSimpleName(),
                        ESTIMATE));
    }

    @Test
    void aTimeoutIsChargedAndARefusedConnectionIsNot() {
        throwing(new UncheckedIOException(new InterruptedIOException("timeout")));
        assertThat(analyze())
                .isEqualTo(failure(FailureCategory.PROVIDER_ERROR, "provider connection failed", ESTIMATE));

        throwing(new UncheckedIOException(new ConnectException("refused")));
        assertThat(analyze()).isEqualTo(failure(FailureCategory.PROVIDER_ERROR, "provider connection failed", null));
    }

    private void answering(ChatResponse response) {
        reset(chatModel);
        when(chatModel.call(any(Prompt.class))).thenReturn(response);
    }

    private static ChatResponse response(
            String finishReason, String text, org.springframework.ai.chat.metadata.Usage usage) {
        var generation = new Generation(
                new AssistantMessage(text),
                ChatGenerationMetadata.builder().finishReason(finishReason).build());
        return new ChatResponse(
                List.of(generation),
                ChatResponseMetadata.builder().model("served").usage(usage).build());
    }

    @ParameterizedTest
    @CsvSource({"stop", "end_turn", "STOP", "something_new", "''"})
    void anyOtherEndWithTextIsForTheValidator(String reason) {
        answering(response(reason, "{}", new DefaultUsage(10, 20)));

        assertThat(analyze()).isEqualTo(new AnalyzerResult.RawOutput("{}", USED));
    }

    @ParameterizedTest
    @CsvSource({
        "length, MALFORMED_OUTPUT, output limit reached",
        "max_tokens, MALFORMED_OUTPUT, output limit reached",
        "content_filter, REFUSED, provider refused",
        "CONTENT_FILTER, REFUSED, provider refused",
        "refusal, REFUSED, provider refused",
        "safety, REFUSED, provider refused"
    })
    void aCutOffOrRefusedAnswerFails(String reason, FailureCategory category, String detail) {
        answering(response(reason, "partial", new DefaultUsage(10, 20)));

        assertThat(analyze()).isEqualTo(failure(category, detail, USED));
    }

    @Test
    void noGenerationAndNoTextAreUnexpected() {
        answering(new ChatResponse(List.of()));
        assertThat(analyze()).isEqualTo(failure(FailureCategory.UNEXPECTED_FORMAT, "no content", ESTIMATE));

        answering(response("stop", "  ", new DefaultUsage(10, 20)));
        assertThat(analyze())
                .isEqualTo(failure(
                        FailureCategory.UNEXPECTED_FORMAT,
                        "no content",
                        new Usage("served", "recipe-analysis-v1", 6, 4096, true)));
    }

    static Stream<org.springframework.ai.chat.metadata.Usage> noTokenCounts() {
        var nulls = mock(org.springframework.ai.chat.metadata.Usage.class);
        when(nulls.getPromptTokens()).thenReturn(null);
        when(nulls.getCompletionTokens()).thenReturn(null);
        return Stream.of(nulls, new EmptyUsage(), new DefaultUsage(0, 0, 0, Map.of()));
    }

    @ParameterizedTest
    @MethodSource("noTokenCounts")
    void missingTokenCountsAreEstimated(org.springframework.ai.chat.metadata.Usage none) {
        answering(response("stop", "{}", none));

        assertThat(analyze())
                .isEqualTo(
                        new AnalyzerResult.RawOutput("{}", new Usage("served", "recipe-analysis-v1", 6, 4096, true)));
    }
}
