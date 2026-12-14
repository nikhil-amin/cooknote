package com.nikhilamin.cooknote.submission.analysis;

import com.anthropic.models.messages.OutputConfig;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Builds the live analyzer, only when {@code COOKNOTE_ANALYZER=claude} (012 research R1, R2, R5,
 * R6). Without it no Anthropic client exists and nothing can leave the machine.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "cooknote.ai.analyzer", havingValue = AiProperties.CLAUDE)
public class ClaudeAnalyzerConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ClaudeAnalyzerConfiguration.class);

    /** Named explicitly so an {@code ANTHROPIC_BASE_URL} left in the environment is not used. */
    private static final String ANTHROPIC_URL = "https://api.anthropic.com";

    private static final Duration MARGIN = Duration.ofSeconds(2);
    private static final Duration MINIMUM = Duration.ofSeconds(5);

    @Bean
    ClaudeRecipeAnalyzer claudeRecipeAnalyzer(
            AiProperties ai, @Value("${cooknote.analysis.timeout}") Duration analysisTimeout) {
        log.info(
                "Recipe analyzer: claude (model {}, budget US${} per month)",
                ai.model(),
                ai.monthlyBudgetUsd().toPlainString());
        return create(ai, analysisTimeout);
    }

    /** One call per attempt: no retries, and a timeout just inside the worker's own. */
    public static ClaudeRecipeAnalyzer create(AiProperties ai, Duration analysisTimeout) {
        Duration timeout = analysisTimeout.minus(MARGIN);
        if (timeout.compareTo(MINIMUM) < 0) {
            timeout = MINIMUM;
        }
        AnthropicChatOptions options = AnthropicChatOptions.builder()
                .apiKey(ai.apiKey())
                .baseUrl(ai.baseUrl() == null ? ANTHROPIC_URL : ai.baseUrl())
                .timeout(timeout)
                .maxRetries(0)
                .model(ai.model())
                .maxTokens(ai.maxOutputTokens())
                .outputSchema(ClaudeRecipeAnalyzer.resource("analyzer-output.schema.json"))
                .effort(OutputConfig.Effort.LOW)
                .build();
        return new ClaudeRecipeAnalyzer(
                AnthropicChatModel.builder().options(options).build(), options);
    }
}
