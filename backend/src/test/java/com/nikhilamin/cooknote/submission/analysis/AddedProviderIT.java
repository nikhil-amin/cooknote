package com.nikhilamin.cooknote.submission.analysis;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.submission.AnalysisWorker;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * A provider the owner added by its starter: CookNote sees only a {@code ChatModel} under an ID it
 * does not know (013 Story 2, research R10).
 */
class AddedProviderIT {

    private static final String RECIPE_JSON = "{\"name\":\"Rice\",\"classification\":\"VEG\",\"ingredients\":"
            + "[{\"name\":\"rice\",\"quantity\":null,\"unit\":null}],\"steps\":[\"Boil.\"],"
            + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null}";

    static class AddedStarter {
        @Bean
        ChatModel addedChatModel() {
            ChatModel model = mock(ChatModel.class);
            var generation = new Generation(
                    new AssistantMessage(RECIPE_JSON),
                    ChatGenerationMetadata.builder()
                            .finishReason("its-own-reason")
                            .build());
            when(model.call(any(Prompt.class)))
                    .thenThrow(new UnsupportedOperationException("something of its own"))
                    .thenReturn(new ChatResponse(
                            List.of(generation),
                            ChatResponseMetadata.builder()
                                    .usage(new DefaultUsage(10, 20))
                                    .build()));
            return model;
        }
    }

    @Test
    void anUnknownFailureCanBeRetriedAndItsUsageNamesIt() throws InterruptedException {
        try (ConfigurableApplicationContext app = StubAnthropicServer.startApplication(
                List.of(
                        "--spring.ai.model.chat=test-provider",
                        "--COOKNOTE_AI_MODEL=added-model",
                        "--COOKNOTE_AI_BASE_URL=http://127.0.0.1:9",
                        "--cooknote.analysis.retry-cooldown=1s"),
                AddedStarter.class)) {
            var jdbc = app.getBean(JdbcTemplate.class);
            var worker = app.getBean(AnalysisWorker.class);
            int port = Integer.parseInt(app.getEnvironment().getRequiredProperty("local.server.port"));
            // Entries other tests left waiting would take this provider's one failure.
            jdbc.update("DELETE FROM submission WHERE status = 'PENDING_ANALYSIS'");
            try (ApiClient client = newUser(port, "Added")) {
                UUID id = submit(client, RECIPE);

                worker.runOnce();

                assertThat(status(jdbc, id)).isEqualTo("FAILED");
                assertThat(client.get("/api/v1/submissions/" + id)
                                .json()
                                .path("failure")
                                .path("kind")
                                .asString())
                        .isEqualTo("ANALYSER_UNAVAILABLE");

                Thread.sleep(Duration.ofMillis(1_100));
                assertThat(client.post("/api/v1/submissions/" + id + "/retry", null)
                                .status())
                        .isEqualTo(202);
                worker.runOnce();

                assertThat(status(jdbc, id)).isEqualTo("SAVED");
                assertThat(jdbc.queryForList(
                                "SELECT provider || ' ' || model FROM analysis_usage WHERE submission_id = ?",
                                String.class,
                                id))
                        .containsExactly("test-provider added-model", "test-provider added-model");
            }
        }
    }
}
