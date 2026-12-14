package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** 012 contracts/configuration.md: binding and startup rules of the AI settings. */
class AiPropertiesTest {

    private static final String KEY = "sk-test-do-not-print";

    private static Map<String, String> claude() {
        Map<String, String> values = new HashMap<>();
        values.put("cooknote.ai.analyzer", "claude");
        values.put("cooknote.ai.api-key", KEY);
        values.put("cooknote.ai.model", "claude-haiku-5-5");
        values.put("cooknote.ai.max-output-tokens", "4096");
        values.put("cooknote.ai.input-price-per-mtok", "0.10");
        values.put("cooknote.ai.output-price-per-mtok", "0.50");
        values.put("cooknote.ai.monthly-budget-usd", "5.00");
        values.put("cooknote.ai.daily-attempts-per-user", "20");
        return values;
    }

    private static AiProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("cooknote.ai", AiProperties.class)
                .get();
    }

    @Test
    void bindsEveryValueAndNeverPrintsTheKey() {
        AiProperties properties = bind(claude());

        assertThat(properties.live()).isTrue();
        assertThat(properties.apiKey()).isEqualTo(KEY);
        assertThat(properties.model()).isEqualTo("claude-haiku-5-5");
        assertThat(properties.maxOutputTokens()).isEqualTo(4096);
        assertThat(properties.inputPricePerMtok()).isEqualByComparingTo(new BigDecimal("0.10"));
        assertThat(properties.outputPricePerMtok()).isEqualByComparingTo(new BigDecimal("0.50"));
        assertThat(properties.monthlyBudgetUsd()).isEqualByComparingTo(new BigDecimal("5"));
        assertThat(properties.dailyAttemptsPerUser()).isEqualTo(20);
        assertThat(properties.baseUrl()).isNull();
        assertThat(properties.toString()).doesNotContain(KEY);
    }

    @Test
    void theFakeNeedsNoKey() {
        Map<String, String> values = claude();
        values.put("cooknote.ai.analyzer", "fake");
        values.put("cooknote.ai.api-key", "");

        assertThat(bind(values).live()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "analyzer, openai, COOKNOTE_ANALYZER",
        "analyzer, '', COOKNOTE_ANALYZER",
        "api-key, '', ANTHROPIC_API_KEY",
        "api-key, '   ', ANTHROPIC_API_KEY",
        "api-key, change-me, ANTHROPIC_API_KEY",
        "model, '', COOKNOTE_AI_MODEL",
        "max-output-tokens, 255, COOKNOTE_AI_MAX_OUTPUT_TOKENS",
        "max-output-tokens, 16001, COOKNOTE_AI_MAX_OUTPUT_TOKENS",
        "input-price-per-mtok, -0.01, COOKNOTE_AI_INPUT_PRICE_PER_MTOK",
        "input-price-per-mtok, 1000000, COOKNOTE_AI_INPUT_PRICE_PER_MTOK",
        "output-price-per-mtok, 0.00001, COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK",
        "monthly-budget-usd, -1, COOKNOTE_AI_MONTHLY_BUDGET_USD",
        "daily-attempts-per-user, 0, COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER"
    })
    void anInvalidValueFailsNamingTheSettingButNotTheKey(String member, String value, String setting) {
        Map<String, String> values = claude();
        values.put("cooknote.ai." + member, value);

        assertThatThrownBy(() -> bind(values))
                .isInstanceOf(BindException.class)
                .rootCause()
                .hasMessageContaining(setting)
                .satisfies(error -> assertThat(error.getMessage()).doesNotContain(KEY));
    }

    @ParameterizedTest
    @CsvSource({
        "max-output-tokens, 256",
        "max-output-tokens, 16000",
        "input-price-per-mtok, 999999.9999",
        "output-price-per-mtok, 0",
        "monthly-budget-usd, 0",
        "daily-attempts-per-user, 1"
    })
    void theLimitsThemselvesAreAllowed(String member, String value) {
        Map<String, String> values = claude();
        values.put("cooknote.ai." + member, value);

        assertThat(bind(values)).isNotNull();
    }

    @Test
    void aModelNameLongerThanItsColumnFails() {
        Map<String, String> values = claude();
        values.put("cooknote.ai.model", "m".repeat(101));

        assertThatThrownBy(() -> bind(values)).rootCause().hasMessageContaining("COOKNOTE_AI_MODEL");
    }
}
