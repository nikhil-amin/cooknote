package com.nikhilamin.cooknote.submission.analysis.eval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import com.nikhilamin.cooknote.submission.analysis.StubOpenAiServer;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

/** The evaluation's own setup, checked in the normal run without any live call (013 Story 5). */
class EvaluationContextTest {

    @Test
    void startsTheConfiguredProviderWithoutADatabaseAndNamesIt() {
        try (StubOpenAiServer stub = new StubOpenAiServer();
                ConfigurableApplicationContext context = EvaluationContext.start(
                        "test",
                        "--spring.ai.model.chat=openai",
                        "--COOKNOTE_AI_MODEL=llama-test",
                        "--COOKNOTE_AI_BASE_URL=" + stub.baseUrl(),
                        "--COOKNOTE_AI_API_KEY=" + StubOpenAiServer.KEY)) {
            assertThat(context.getBean(RecipeAnalyzer.class).info().provider()).isEqualTo("openai");

            String header = EvaluationContext.header(context.getBean(AiProperties.class));

            assertThat(header)
                    .contains("Provider: openai", "Model: llama-test", "Host: 127.0.0.1", "Native schema: yes", "US$")
                    .doesNotContain(StubOpenAiServer.KEY, "/v1");
            assertThat(stub.calls()).isZero();
        }
    }

    @Test
    void refusesNotConfigured() {
        assertThatThrownBy(() -> EvaluationContext.start("test", "--spring.ai.model.chat=none"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nothing to evaluate")
                .hasMessageContaining("COOKNOTE_ANALYZER");
    }
}
