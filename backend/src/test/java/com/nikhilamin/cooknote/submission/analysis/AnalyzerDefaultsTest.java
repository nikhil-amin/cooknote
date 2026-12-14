package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/** 013 research R2: what CookNote passes to the chosen provider, and what it leaves alone. */
class AnalyzerDefaultsTest {

    /** An environment holding only the given settings, never the machine's own. */
    private static ConfigurableEnvironment process(Map<String, Object> settings) {
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        Map<String, Object> values = new LinkedHashMap<>(settings);
        values.putIfAbsent("cooknote.analysis.timeout", "30s");
        environment.getPropertySources().addFirst(new MapPropertySource("settings", values));
        new AnalyzerDefaults().postProcessEnvironment(environment, new SpringApplication());
        return environment;
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "none", "None", "fake", "FAKE"})
    void notConfiguredSelectsNoModelAndAddsNoProviderDefaults(String provider) {
        ConfigurableEnvironment environment =
                process(provider == null ? Map.of() : Map.of("spring.ai.model.chat", provider));

        assertThat(environment.getProperty("spring.ai.model.chat")).isEqualTo("none");
        assertThat(environment.getPropertySources().contains(AnalyzerDefaults.SOURCE))
                .isFalse();
        assertThat(environment.getProperty(AnalyzerDefaults.REMOVED_FAKE_PROPERTY, Boolean.class, false))
                .isEqualTo(provider != null && provider.equalsIgnoreCase("fake"));
    }

    @ParameterizedTest
    @CsvSource({"claude, anthropic", "Claude, anthropic", "OpenAI, openai", "my-provider, my-provider"})
    void theProviderIdIsNormalised(String configured, String id) {
        assertThat(process(Map.of("spring.ai.model.chat", configured)).getProperty("spring.ai.model.chat"))
                .isEqualTo(id);
    }

    @ParameterizedTest
    @CsvSource({
        "openai, spring.ai.openai",
        "anthropic, spring.ai.anthropic",
        "mistral, spring.ai.mistralai",
        "google-genai, spring.ai.google.genai",
        "bedrock-converse, spring.ai.bedrock.converse",
        "my-provider, spring.ai.my-provider"
    })
    void theSettingsGoToTheProvidersOwnProperties(String id, String prefix) {
        ConfigurableEnvironment environment = process(Map.of(
                "spring.ai.model.chat", id,
                "COOKNOTE_AI_MODEL", " a-model ",
                "COOKNOTE_AI_BASE_URL", "https://llm.example/v1",
                "COOKNOTE_AI_API_KEY", "a-key"));

        assertThat(environment.getProperty(prefix + ".chat.model")).isEqualTo("a-model");
        assertThat(environment.getProperty(prefix + ".base-url")).isEqualTo("https://llm.example/v1");
        assertThat(environment.getProperty(prefix + ".api-key")).isEqualTo("a-key");
        assertThat(environment.getProperty(prefix + ".max-retries")).isEqualTo("0");
        assertThat(environment.getProperty(prefix + ".chat.max-retries")).isEqualTo("0");
        assertThat(environment.getProperty("spring.ai.retry.max-attempts")).isEqualTo("0");
        assertThat(environment.getProperty(prefix + ".timeout")).isEqualTo("28000ms");
        assertThat(environment.getProperty("cooknote.ai.connection.model")).isEqualTo("a-model");
        assertThat(environment.getProperty("cooknote.ai.connection.api-key")).isEqualTo("a-key");
    }

    @Test
    void theTimeoutHasAFloorAndReachesProvidersWithoutASetting() {
        ConfigurableEnvironment environment =
                process(Map.of("spring.ai.model.chat", "mistral", "cooknote.analysis.timeout", "3s"));

        assertThat(environment.getProperty("spring.ai.mistralai.timeout")).isEqualTo("5000ms");
        assertThat(environment.getProperty("spring.http.clients.read-timeout")).isEqualTo("5000ms");
    }

    @ParameterizedTest
    @CsvSource({
        "anthropic, https://api.anthropic.com",
        "openai, https://api.openai.com/v1",
        "ollama, http://localhost:11434"
    })
    void aBlankAddressBecomesTheProvidersOwn(String id, String address) {
        ConfigurableEnvironment environment = process(Map.of("spring.ai.model.chat", id, "COOKNOTE_AI_BASE_URL", "  "));

        assertThat(environment.getProperty("spring.ai." + id + ".base-url")).isEqualTo(address);
    }

    @Test
    void anthropicHasADefaultModelAndReadsItsOldKey() {
        ConfigurableEnvironment environment =
                process(Map.of("spring.ai.model.chat", "claude", "ANTHROPIC_API_KEY", "old-key"));

        assertThat(environment.getProperty("spring.ai.anthropic.chat.model")).isEqualTo("claude-haiku-5-5");
        assertThat(environment.getProperty("spring.ai.anthropic.api-key")).isEqualTo("old-key");
    }

    @Test
    void theOldKeyStandsInForAPlaceholderButNeverGoesToAnotherProvider() {
        Map<String, Object> anthropic = Map.of(
                "spring.ai.model.chat", "anthropic",
                "COOKNOTE_AI_API_KEY", "change-me",
                "ANTHROPIC_API_KEY", "old-key");
        Map<String, Object> openai = Map.of(
                "spring.ai.model.chat", "openai",
                "COOKNOTE_AI_API_KEY", "change-me",
                "ANTHROPIC_API_KEY", "old-key");

        assertThat(process(anthropic).getProperty("spring.ai.anthropic.api-key"))
                .isEqualTo("old-key");
        assertThat(process(openai).getProperty("spring.ai.openai.api-key")).isEqualTo("unused");
    }

    @Test
    void theOwnersOwnPropertiesWinAndAreWhatGetsChecked() {
        ConfigurableEnvironment environment = process(Map.of(
                "spring.ai.model.chat", "openai",
                "COOKNOTE_AI_MODEL", "from-env",
                "spring.ai.openai.chat.model", "set-directly",
                "spring.ai.openai.max-retries", "2"));

        assertThat(environment.getProperty("spring.ai.openai.chat.model")).isEqualTo("set-directly");
        assertThat(environment.getProperty("spring.ai.openai.max-retries")).isEqualTo("2");
        assertThat(environment.getProperty("cooknote.ai.connection.model")).isEqualTo("set-directly");
    }
}
