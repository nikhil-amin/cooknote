package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Which analyzer runs (013 research R1, R3, R8, contracts/configuration.md). No request leaves the
 * test.
 */
@ExtendWith(OutputCaptureExtension.class)
class AnalyzerSelectionIT {

    private static final String KEY = "sk-test-do-not-print";
    private static final String ZERO_PRICES = "AI prices are 0";

    /** The whole application; blank values keep the developer's environment from filling them. */
    private static ConfigurableApplicationContext start(String provider, String... settings) {
        List<String> arguments = new ArrayList<>(List.of(
                "--spring.ai.model.chat=" + provider,
                "--COOKNOTE_AI_MODEL=",
                "--COOKNOTE_AI_BASE_URL=",
                "--COOKNOTE_AI_API_KEY=",
                "--ANTHROPIC_API_KEY="));
        // A second argument of the same name would be joined to the first, so replace it.
        for (String setting : settings) {
            String name = setting.substring(0, setting.indexOf('=') + 1);
            arguments.removeIf(argument -> argument.startsWith(name));
            arguments.add(setting);
        }
        return StubAnthropicServer.startApplication(arguments);
    }

    @Test
    void nothingIsConfiguredByDefault(CapturedOutput output) {
        // As .env.example has it, whatever the machine's own environment holds.
        try (ConfigurableApplicationContext app = start("", "--COOKNOTE_ANALYZER=")) {
            assertThat(app.getBeanNamesForType(RecipeAnalyzer.class)).isEmpty();
            assertThat(app.getBeanNamesForType(ChatModel.class)).isEmpty();
            assertThat(output.getAll())
                    .contains("Analysis: not set up")
                    .doesNotContain("Recipe analyzer:", "fake", ZERO_PRICES);
        }
    }

    @Test
    void fakeIsTreatedAsNotConfigured(CapturedOutput output) {
        try (ConfigurableApplicationContext app = start("fake")) {
            assertThat(app.getBeanNamesForType(RecipeAnalyzer.class)).isEmpty();
            assertThat(app.getBeanNamesForType(ChatModel.class)).isEmpty();
            assertThat(output.getAll()).contains("Analysis: not set up", "the fake analyzer was removed");
        }
    }

    @ParameterizedTest
    @CsvSource({"openai, openai", "anthropic, anthropic", "claude, anthropic"})
    void aLiveProviderGivesOneChatModelAndItsAnalyzer(String configured, String id) {
        try (ConfigurableApplicationContext app =
                start(configured, "--COOKNOTE_AI_MODEL=a-model", "--COOKNOTE_AI_API_KEY=" + KEY)) {
            assertThat(app.getBeansOfType(RecipeAnalyzer.class).values())
                    .singleElement()
                    .isInstanceOf(ChatModelRecipeAnalyzer.class);
            assertThat(app.getBeanNamesForType(ChatModel.class)).hasSize(1);
            assertThat(app.getBean(RecipeAnalyzer.class).info())
                    .isEqualTo(new AnalyzerInfo("a-model", "recipe-analysis-v1", id));
        }
    }

    @Test
    void anOpenAiCompatibleServiceIsNamedAndWarnedAboutItsMissingPrices(CapturedOutput output) {
        try (ConfigurableApplicationContext app = start(
                "openai",
                "--COOKNOTE_AI_MODEL=llama-test",
                "--COOKNOTE_AI_BASE_URL=https://api.groq.com/openai/v1",
                "--COOKNOTE_AI_API_KEY=" + KEY,
                "--cooknote.ai.input-price-per-mtok=",
                "--cooknote.ai.output-price-per-mtok=")) {
            assertThat(output.getAll())
                    .contains("Recipe analyzer: openai (model llama-test, notice \"Groq\", budget US$5.00 per month)")
                    .containsOnlyOnce(ZERO_PRICES)
                    .doesNotContain(KEY);
        }
    }

    @ParameterizedTest
    @CsvSource({"anthropic, https://api.anthropic.com", "openai, http://localhost:11434/v1"})
    void anthropicAndALocalModelAreNotWarned(String provider, String address, CapturedOutput output) {
        try (ConfigurableApplicationContext app = start(
                provider,
                "--COOKNOTE_AI_MODEL=a-model",
                "--COOKNOTE_AI_BASE_URL=" + address,
                "--COOKNOTE_AI_API_KEY=" + KEY,
                "--cooknote.ai.input-price-per-mtok=",
                "--cooknote.ai.output-price-per-mtok=")) {
            assertThat(output.getAll()).doesNotContain(ZERO_PRICES, KEY);
        }
    }

    @Test
    void aLocalModelNeedsNoKey(CapturedOutput output) {
        try (ConfigurableApplicationContext app =
                start("openai", "--COOKNOTE_AI_MODEL=llama-test", "--COOKNOTE_AI_BASE_URL=http://localhost:9/v1")) {
            assertThat(output.getAll()).contains("(model llama-test, local, budget");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"openai", "anthropic"})
    void aHostedProviderWithoutAKeyDoesNotStart(String provider) {
        assertThatThrownBy(() -> start(provider, "--COOKNOTE_AI_MODEL=a-model", "--COOKNOTE_AI_API_KEY=change-me"))
                .rootCause()
                .hasMessage(provider + " needs an API key: set COOKNOTE_AI_API_KEY in .env.");
    }

    @Test
    void aMissingModelIsNamedWithoutTheKey(CapturedOutput output) {
        assertThatThrownBy(() -> start("openai", "--COOKNOTE_AI_API_KEY=" + KEY))
                .rootCause()
                .hasMessageContaining("COOKNOTE_AI_MODEL");
        assertThat(output.getAll()).doesNotContain(KEY);
    }

    @Test
    void aProviderWhoseStarterIsMissingSaysWhichToAdd() {
        assertThatThrownBy(() -> start("ollama", "--COOKNOTE_AI_MODEL=llama-test"))
                .rootCause()
                .hasMessageContaining("add spring-ai-starter-model-ollama to backend/pom.xml");
    }

    @Test
    void anAnalyzerThatIsNoProviderIdIsNamedAtStartup() {
        assertThatThrownBy(() -> start("not a provider")).rootCause().hasMessageContaining("COOKNOTE_ANALYZER");
    }
}
