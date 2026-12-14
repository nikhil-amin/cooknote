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

/** 013 contracts/configuration.md and research R8: binding, defaults and startup rules. */
class AiPropertiesTest {

    private static final String KEY = "sk-test-do-not-print";

    private static Map<String, String> settings(String provider, String baseUrl) {
        Map<String, String> values = new HashMap<>();
        values.put("cooknote.ai.provider", provider);
        values.put("cooknote.ai.connection.model", "a-model");
        values.put("cooknote.ai.connection.base-url", baseUrl);
        values.put("cooknote.ai.connection.api-key", KEY);
        values.put("cooknote.ai.max-output-tokens", "4096");
        values.put("cooknote.ai.input-price-per-mtok", "");
        values.put("cooknote.ai.output-price-per-mtok", "");
        values.put("cooknote.ai.monthly-budget-usd", "5.00");
        values.put("cooknote.ai.daily-attempts-per-user", "20");
        return values;
    }

    private static Map<String, String> groq() {
        return settings("openai", "https://api.groq.com/openai/v1");
    }

    private static AiProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("cooknote.ai", AiProperties.class)
                .get();
    }

    @Test
    void bindsAHostedProviderAndNeverPrintsTheKey() {
        AiProperties properties = bind(groq());

        assertThat(properties.configured()).isTrue();
        assertThat(properties.local()).isFalse();
        assertThat(properties.providerName()).isEqualTo("Groq");
        assertThat(properties.model()).isEqualTo("a-model");
        assertThat(properties.nativeSchema()).isTrue();
        assertThat(properties.inputPricePerMtok()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(properties.outputPricePerMtok()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(properties.toString()).doesNotContain(KEY);
        assertThat(properties.connection().toString()).doesNotContain(KEY);
    }

    @Test
    void notConfiguredNeedsNothing() {
        Map<String, String> values = settings("none", "");
        values.put("cooknote.ai.connection.model", "");
        values.put("cooknote.ai.connection.api-key", "");

        AiProperties properties = bind(values);

        assertThat(properties.configured()).isFalse();
        assertThat(properties.local()).isFalse();
    }

    @Test
    void anthropicKeepsItsPrices() {
        AiProperties properties = bind(settings("anthropic", "https://api.anthropic.com"));

        assertThat(properties.providerName()).isEqualTo("Anthropic");
        assertThat(properties.inputPricePerMtok()).isEqualByComparingTo("0.10");
        assertThat(properties.outputPricePerMtok()).isEqualByComparingTo("0.50");
    }

    @ParameterizedTest
    @CsvSource({
        "http://localhost:11434/v1, true",
        "http://127.0.0.1:1234/v1, true",
        "'http://[::1]:11434', true",
        "http://10.1.2.3/v1, true",
        "http://172.16.0.1/v1, true",
        "http://172.31.255.1/v1, true",
        "http://172.32.0.1/v1, false",
        "http://192.168.1.5/v1, true",
        "http://gpu-box.local:8000/v1, true",
        "https://api.groq.com/openai/v1, false",
        "https://10.example.com/v1, false",
        "https://8.8.8.8/v1, false"
    })
    void aLocalModelIsRecognisedByItsAddress(String address, boolean local) {
        assertThat(bind(settings("openai", address)).local()).isEqualTo(local);
    }

    @Test
    void whetherItIsLocalCanBeSaid() {
        Map<String, String> values = groq();
        values.put("cooknote.ai.local", "true");
        values.put("cooknote.ai.connection.api-key", "unused");

        assertThat(bind(values).local()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
        "openai, https://api.groq.com/openai/v1, Groq",
        "openai, https://openrouter.ai/api/v1, Openrouter",
        "openai, https://api.openai.com/v1, OpenAI",
        "openai, https://8.8.8.8/v1, OpenAI",
        "mistral, '', Mistral AI",
        "google-genai, '', Google",
        "deepseek, '', DeepSeek",
        "my-provider, '', My-provider"
    })
    void theNoticeNameIsWorkedOut(String provider, String address, String name) {
        assertThat(bind(settings(provider, address)).providerName()).isEqualTo(name);
    }

    @Test
    void theNoticeNameCanBeSet() {
        Map<String, String> values = groq();
        values.put("cooknote.ai.provider-name", " Groq (free) ");

        assertThat(bind(values).providerName()).isEqualTo("Groq (free)");
    }

    @Test
    void aProviderWithoutApiKeysNeedsNone() {
        Map<String, String> values = settings("bedrock-converse", "");
        values.put("cooknote.ai.connection.api-key", "");

        assertThat(bind(values).providerName()).isEqualTo("Amazon Bedrock");
    }

    @ParameterizedTest
    @CsvSource({
        "provider, '', COOKNOTE_ANALYZER",
        "provider, Not An Id, COOKNOTE_ANALYZER",
        "connection.api-key, '', COOKNOTE_AI_API_KEY",
        "connection.api-key, '   ', COOKNOTE_AI_API_KEY",
        "connection.api-key, change-me, COOKNOTE_AI_API_KEY",
        "connection.api-key, unused, COOKNOTE_AI_API_KEY",
        "connection.model, '', COOKNOTE_AI_MODEL",
        "connection.base-url, api.groq.com, COOKNOTE_AI_BASE_URL",
        "provider-name, <b>Groq</b>, COOKNOTE_AI_PROVIDER_NAME",
        "max-output-tokens, 255, COOKNOTE_AI_MAX_OUTPUT_TOKENS",
        "max-output-tokens, 16001, COOKNOTE_AI_MAX_OUTPUT_TOKENS",
        "input-price-per-mtok, -0.01, COOKNOTE_AI_INPUT_PRICE_PER_MTOK",
        "input-price-per-mtok, 1000000, COOKNOTE_AI_INPUT_PRICE_PER_MTOK",
        "output-price-per-mtok, 0.00001, COOKNOTE_AI_OUTPUT_PRICE_PER_MTOK",
        "monthly-budget-usd, -1, COOKNOTE_AI_MONTHLY_BUDGET_USD",
        "daily-attempts-per-user, 0, COOKNOTE_AI_DAILY_ATTEMPTS_PER_USER"
    })
    void aWrongValueFailsNamingTheSettingButNotTheKey(String member, String value, String setting) {
        Map<String, String> values = groq();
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
        Map<String, String> values = groq();
        values.put("cooknote.ai." + member, value);

        assertThat(bind(values)).isNotNull();
    }

    @Test
    void aModelNameLongerThanItsColumnFails() {
        Map<String, String> values = groq();
        values.put("cooknote.ai.connection.model", "m".repeat(101));

        assertThatThrownBy(() -> bind(values)).rootCause().hasMessageContaining("COOKNOTE_AI_MODEL");
    }
}
