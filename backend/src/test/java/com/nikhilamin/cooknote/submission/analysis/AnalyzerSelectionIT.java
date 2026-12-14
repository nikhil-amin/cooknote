package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.CookNoteApplication;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.PostgresTestcontainer.ConnectionDetails;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;

/** Which analyzer runs (012 research R2, contracts/configuration.md). No request leaves the test. */
@ExtendWith(OutputCaptureExtension.class)
class AnalyzerSelectionIT {

    private static ConfigurableApplicationContext start(String... extra) {
        ConnectionDetails db = PostgresTestcontainer.connectionDetails();
        List<String> arguments = new ArrayList<>(List.of(
                "--server.port=0",
                "--spring.datasource.url=" + db.jdbcUrl(),
                "--spring.datasource.username=" + db.username(),
                "--spring.datasource.password=" + db.password()));
        arguments.addAll(List.of(extra));
        return new SpringApplicationBuilder(CookNoteApplication.class)
                .profiles("test")
                .run(arguments.toArray(String[]::new));
    }

    @Test
    void theFakeIsUsedByDefaultAndNoProviderClientExists(CapturedOutput output) {
        try (ConfigurableApplicationContext app = start()) {
            assertThat(app.getBean(RecipeAnalyzer.class)).isInstanceOf(FakeRecipeAnalyzer.class);
            assertThat(app.getBeanNamesForType(ChatModel.class)).isEmpty();
            assertThat(output.getAll()).contains("Recipe analyzer: fake");
        }
    }

    @Test
    void claudeWithAKeyUsesClaudeAndSaysSo(CapturedOutput output) {
        try (ConfigurableApplicationContext app = start(
                        "--cooknote.ai.analyzer=claude",
                        "--cooknote.ai.api-key=" + StubAnthropicServer.KEY,
                        "--cooknote.ai.base-url=http://127.0.0.1:9");
                ApiClient client = SubmissionTestSupport.newUser(
                        Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port")), "Told")) {
            assertThat(app.getBean(RecipeAnalyzer.class)).isInstanceOf(ClaudeRecipeAnalyzer.class);
            assertThat(output.getAll())
                    .contains("Recipe analyzer: claude (model claude-haiku-5-5, budget US$5.00 per month)")
                    .doesNotContain(StubAnthropicServer.KEY);
            assertThat(client.get("/api/v1/submissions/settings")
                            .json()
                            .path("aiProvider")
                            .asString())
                    .isEqualTo("ANTHROPIC");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "change-me"})
    void claudeWithoutAKeyDoesNotStart(String key) {
        assertThatThrownBy(() -> start("--cooknote.ai.analyzer=claude", "--cooknote.ai.api-key=" + key))
                .rootCause()
                .hasMessage("COOKNOTE_ANALYZER=claude needs ANTHROPIC_API_KEY.");
    }

    @Test
    void anUnknownAnalyzerIsNamedAtStartup() {
        assertThatThrownBy(() -> start("--cooknote.ai.analyzer=gpt"))
                .rootCause()
                .hasMessageContaining("COOKNOTE_ANALYZER");
    }
}
