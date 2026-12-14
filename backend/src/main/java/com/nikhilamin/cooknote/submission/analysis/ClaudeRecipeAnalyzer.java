package com.nikhilamin.cooknote.submission.analysis;

import com.anthropic.errors.AnthropicInvalidDataException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.nikhilamin.cooknote.submission.usage.CostCalculator;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

/**
 * Asks Claude to structure one recipe (012 research R3, R4, contracts/analyzer-contract.md). Only
 * the three texts are sent. The answer is returned as it came; {@link DraftValidator} decides
 * whether it is usable.
 */
public class ClaudeRecipeAnalyzer implements RecipeAnalyzer {

    static final String PROMPT_VERSION = "recipe-analysis-v1";

    private static final Logger log = LoggerFactory.getLogger(ClaudeRecipeAnalyzer.class);
    private static final Set<Integer> SETTINGS_PROBLEMS = Set.of(400, 401, 403, 404, 413);

    private final ChatModel chatModel;
    private final AnthropicChatOptions options;
    private final AnalyzerInfo info;
    private final String systemPrompt = resource(PROMPT_VERSION + ".txt");

    ClaudeRecipeAnalyzer(ChatModel chatModel, AnthropicChatOptions options) {
        this.chatModel = chatModel;
        this.options = options;
        this.info = new AnalyzerInfo(options.getModel(), PROMPT_VERSION);
    }

    @Override
    public AnalyzerInfo info() {
        return info;
    }

    /**
     * One call, no retries. Every provider problem comes back as a failure; details carry a status,
     * a stop reason or a class name, never text, because an error body can quote the recipe.
     */
    @Override
    public AnalyzerResult analyze(AnalysisRequest request) {
        ChatResponse response;
        try {
            response = chatModel.call(new Prompt(
                    List.of(new SystemMessage(systemPrompt), new UserMessage(userMessage(request))), options));
        } catch (RuntimeException ex) {
            return failed(request, ex);
        }
        Generation generation = response.getResult();
        if (generation == null) {
            // Spring AI drops the stop reason and usage of an answer with no content, which a
            // refusal can be (note on ADR-0017). It was answered, so it may have been billed.
            return failure(FailureCategory.UNEXPECTED_FORMAT, "no content", estimate(request));
        }
        var tokens = response.getMetadata().getUsage();
        var usage = new Usage(
                info.model(), info.promptVersion(), tokens.getPromptTokens(), tokens.getCompletionTokens(), false);
        String stopReason = String.valueOf(generation.getMetadata().getFinishReason());
        return switch (stopReason) {
            case "end_turn" ->
                new AnalyzerResult.RawOutput(generation.getOutput().getText(), usage);
            case "max_tokens" -> failure(FailureCategory.MALFORMED_OUTPUT, "output limit reached", usage);
            case "refusal" -> failure(FailureCategory.REFUSED, "provider refused", usage);
            default -> failure(FailureCategory.UNEXPECTED_FORMAT, "stop reason " + stopReason, usage);
        };
    }

    /** Maps what the SDK threw, however Spring AI wrapped it (research R5). */
    private AnalyzerResult failed(AnalysisRequest request, RuntimeException thrown) {
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            if (cause instanceof AnthropicServiceException service) {
                return refusedByProvider(service);
            }
            if (cause instanceof AnthropicInvalidDataException) {
                return failure(FailureCategory.PROVIDER_ERROR, "unreadable answer", estimate(request));
            }
            if (cause instanceof AnthropicIoException) {
                // A request that timed out may still be answered and billed; a refused connection not.
                return failure(
                        FailureCategory.PROVIDER_ERROR,
                        "provider connection failed",
                        timedOut(cause) ? estimate(request) : null);
            }
        }
        return failure(
                FailureCategory.PROVIDER_ERROR,
                "analyzer error " + thrown.getClass().getSimpleName(),
                estimate(request));
    }

    private static AnalyzerResult refusedByProvider(AnthropicServiceException service) {
        int status = service.statusCode();
        // These mean the key, the model or the request is wrong: the owner has to act.
        if (SETTINGS_PROBLEMS.contains(status)) {
            log.error(
                    "Anthropic refused the request [status={}, error={}]",
                    status,
                    service.getClass().getSimpleName());
        }
        return failure(
                status == 429 ? FailureCategory.RATE_LIMITED : FailureCategory.PROVIDER_ERROR,
                "provider status " + status,
                null);
    }

    private static boolean timedOut(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof InterruptedIOException) {
                return true;
            }
        }
        return false;
    }

    private static AnalyzerResult failure(FailureCategory category, String detail, @Nullable Usage usage) {
        return new AnalyzerResult.ProviderFailure(category, detail, usage);
    }

    /** Research R6: the texts over three, and the whole output limit. */
    private Usage estimate(AnalysisRequest request) {
        int characters = characters(request.title()) + characters(request.ingredients()) + characters(request.method());
        return new Usage(
                info.model(),
                info.promptVersion(),
                CostCalculator.estimatedInputTokens(characters),
                options.getMaxTokens(),
                true);
    }

    private static int characters(@Nullable String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    /** The texts between tags; a closing tag typed by the user cannot end one early. */
    private static String userMessage(AnalysisRequest request) {
        StringBuilder message = new StringBuilder();
        tag(message, "title", request.title());
        tag(message, "ingredients", request.ingredients());
        tag(message, "method", request.method());
        return message.toString().stripTrailing();
    }

    private static void tag(StringBuilder message, String name, @Nullable String text) {
        if (text != null) {
            message.append('<')
                    .append(name)
                    .append('>')
                    .append(text.replace("</", "<\\/"))
                    .append("</")
                    .append(name)
                    .append(">\n");
        }
    }

    static String resource(String name) {
        try {
            return new ClassPathResource("submission/prompts/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Override
    public String toString() {
        return "ClaudeRecipeAnalyzer[model=" + info.model() + "]";
    }
}
