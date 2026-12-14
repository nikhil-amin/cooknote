package com.nikhilamin.cooknote.submission.analysis;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The AI settings (012 contracts/configuration.md). Startup fails with a message naming the setting
 * if a value is out of range; the key itself is never part of a message.
 *
 * @param analyzer {@code fake} (default, and every test) or {@code claude}
 * @param apiKey the Anthropic key, needed only with {@code claude}
 * @param model the model the live analyzer asks for
 * @param maxOutputTokens the most tokens one answer may have
 * @param inputPricePerMtok US dollars per million input tokens, for the estimate
 * @param outputPricePerMtok US dollars per million output tokens, for the estimate
 * @param monthlyBudgetUsd analysis stops when the month's estimate reaches it
 * @param dailyAttemptsPerUser analyses one user may start in any 24 hours
 * @param baseUrl test only: where the stub provider listens
 */
@ConfigurationProperties("cooknote.ai")
public record AiProperties(
        String analyzer,
        @Nullable String apiKey,
        String model,
        int maxOutputTokens,
        BigDecimal inputPricePerMtok,
        BigDecimal outputPricePerMtok,
        BigDecimal monthlyBudgetUsd,
        int dailyAttemptsPerUser,
        @Nullable String baseUrl) {

    static final String FAKE = "fake";
    static final String CLAUDE = "claude";

    private static final int MODEL_MAX = 100;
    private static final BigDecimal PRICE_MAX = new BigDecimal("999999.9999");

    public AiProperties {
        if (!FAKE.equalsIgnoreCase(analyzer) && !CLAUDE.equalsIgnoreCase(analyzer)) {
            throw new IllegalArgumentException("COOKNOTE_ANALYZER must be fake or claude.");
        }
        if (CLAUDE.equalsIgnoreCase(analyzer) && (apiKey == null || apiKey.isBlank() || apiKey.equals("change-me"))) {
            throw new IllegalArgumentException("COOKNOTE_ANALYZER=claude needs ANTHROPIC_API_KEY.");
        }
        if (model == null || model.isBlank() || model.length() > MODEL_MAX) {
            throw new IllegalArgumentException(
                    "COOKNOTE_AI_MODEL must be a model name of at most " + MODEL_MAX + " characters.");
        }
        if (maxOutputTokens < 256 || maxOutputTokens > 16_000) {
            throw new IllegalArgumentException("COOKNOTE_AI_MAX_OUTPUT_TOKENS must be from 256 to 16000.");
        }
        requirePrice(inputPricePerMtok, "COOKNOTE_AI_INPUT_PRICE_PER_MTOK");
        requirePrice(outputPricePerMtok, "COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK");
        if (monthlyBudgetUsd == null || monthlyBudgetUsd.signum() < 0) {
            throw new IllegalArgumentException("COOKNOTE_AI_MONTHLY_BUDGET_USD must be 0 or more.");
        }
        if (dailyAttemptsPerUser < 1) {
            throw new IllegalArgumentException("COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER must be 1 or more.");
        }
        baseUrl = baseUrl == null || baseUrl.isBlank() ? null : baseUrl;
    }

    private static void requirePrice(BigDecimal price, String setting) {
        if (price == null
                || price.signum() < 0
                || price.compareTo(PRICE_MAX) > 0
                || price.stripTrailingZeros().scale() > 4) {
            throw new IllegalArgumentException(
                    setting + " must be from 0 to " + PRICE_MAX + " with at most 4 decimal places.");
        }
    }

    /** Whether recipes are sent to a live provider. */
    public boolean live() {
        return CLAUDE.equalsIgnoreCase(analyzer);
    }

    @Override
    public String toString() {
        return "AiProperties[analyzer=" + analyzer + ", model=" + model + "]";
    }
}
