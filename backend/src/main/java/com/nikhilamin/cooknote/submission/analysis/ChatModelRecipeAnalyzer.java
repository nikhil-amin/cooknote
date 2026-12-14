package com.nikhilamin.cooknote.submission.analysis;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.StructuredOutputChatOptions;
import org.springframework.core.io.ClassPathResource;

/**
 * Asks any Spring AI chat model to structure one recipe (013 research R3 to R7, ADR-0018,
 * contracts/analyzer-contract.md). Only the three texts are sent. The answer is returned as it came;
 * {@link DraftValidator} decides whether it is usable. No provider type appears here.
 */
public class ChatModelRecipeAnalyzer implements RecipeAnalyzer {

    static final String PROMPT_VERSION = "recipe-analysis-v1";

    /** The width of {@code analysis_usage.model}. */
    private static final int MODEL_MAX = 100;

    private final ChatModel chatModel;
    private final @Nullable ChatOptions options;
    private final AnalyzerInfo info;
    private final int maxOutputTokens;
    private final String systemPrompt = resource(PROMPT_VERSION + ".txt");

    ChatModelRecipeAnalyzer(ChatModel chatModel, AiProperties ai) {
        this.chatModel = chatModel;
        ChatOptions defaults = chatModel.getOptions();
        String model = defaults == null ? null : defaults.getModel();
        this.info = new AnalyzerInfo(
                model == null || model.isBlank() ? String.valueOf(ai.model()) : model, PROMPT_VERSION, ai.provider());
        Integer limit = defaults == null ? null : defaults.getMaxTokens();
        this.maxOutputTokens = limit == null ? ai.maxOutputTokens() : limit;
        this.options = ai.nativeSchema() ? withSchema(defaults) : defaults;
    }

    /** The provider's own options, asking for the output schema where it can be asked for. */
    private static @Nullable ChatOptions withSchema(@Nullable ChatOptions defaults) {
        if (defaults instanceof StructuredOutputChatOptions structured
                && structured.mutate() instanceof StructuredOutputChatOptions.Builder<?> builder) {
            return builder.outputSchema(resource("analyzer-output.schema.json")).build();
        }
        return defaults;
    }

    @Override
    public AnalyzerInfo info() {
        return info;
    }

    /** One call, no retries. Every provider problem comes back as a failure. */
    @Override
    public AnalyzerResult analyze(AnalysisRequest request) {
        List<Message> messages = List.of(new SystemMessage(systemPrompt), new UserMessage(userMessage(request)));
        ChatResponse response;
        try {
            response = chatModel.call(options == null ? new Prompt(messages) : new Prompt(messages, options));
        } catch (RuntimeException ex) {
            return ProviderFailures.of(ex, estimate(request, info.model()));
        }
        Generation generation = response.getResult();
        if (generation == null) {
            // Some providers report nothing for an answer with no content, which a refusal can be.
            // It was answered, so it may have been billed.
            return ProviderFailures.failure(
                    FailureCategory.UNEXPECTED_FORMAT, "no content", estimate(request, info.model()));
        }
        Usage usage = usage(request, response);
        var failed = ProviderFailures.of(generation.getMetadata(), usage);
        if (failed != null) {
            return failed;
        }
        String text = generation.getOutput().getText();
        if (text == null || text.isBlank()) {
            return ProviderFailures.failure(
                    FailureCategory.UNEXPECTED_FORMAT, "no content", estimate(request, usage.model()));
        }
        return new AnalyzerResult.RawOutput(text, usage);
    }

    /** What the answer reports, or the estimate where it reports no token counts. */
    private Usage usage(AnalysisRequest request, ChatResponse response) {
        var metadata = response.getMetadata();
        String model = metadata.getModel();
        if (model == null || model.isBlank()) {
            model = info.model();
        } else if (model.length() > MODEL_MAX) {
            model = model.substring(0, MODEL_MAX);
        }
        var tokens = metadata.getUsage();
        Integer input = tokens == null ? null : tokens.getPromptTokens();
        Integer output = tokens == null ? null : tokens.getCompletionTokens();
        if (input == null || output == null || (input == 0 && output == 0)) {
            return estimate(request, model);
        }
        return new Usage(model, PROMPT_VERSION, input, output, false);
    }

    private Usage estimate(AnalysisRequest request, String model) {
        return ProviderFailures.estimate(request, model, PROMPT_VERSION, maxOutputTokens);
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
        return "ChatModelRecipeAnalyzer[provider=" + info.provider() + ", model=" + info.model() + "]";
    }
}
