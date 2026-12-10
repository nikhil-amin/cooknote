package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.saveBody;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Another user's submission is answered exactly like an unknown one on every endpoint, and
 * nothing changes (SC-008, FR-026; spec US3 scenario 2).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SubmissionOwnershipIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    void foreignIdsAreNotFoundOnEveryEndpoint() {
        try (ApiClient owner = newUser(port, "Owner");
                ApiClient intruder = newUser(port, "Intruder")) {
            UUID ready = submit(owner, RECIPE);
            worker.runOnce();
            UUID failed = submit(owner, RECIPE + "\n#fake:provider-error");
            worker.runOnce();
            clock.advance(Duration.ofSeconds(61));
            UUID unknown = UUID.randomUUID();

            List<BiFunction<ApiClient, UUID, Response>> endpoints = List.of(
                    (client, id) -> client.get("/api/v1/submissions/" + id),
                    (client, id) -> client.post("/api/v1/submissions/" + id + "/retry", null),
                    (client, id) -> client.post("/api/v1/submissions/" + id + "/recipe", saveBody("Mine now")));

            for (BiFunction<ApiClient, UUID, Response> endpoint : endpoints) {
                for (UUID foreign : List.of(ready, failed)) {
                    Response response = endpoint.apply(intruder, foreign);
                    Response unknownResponse = endpoint.apply(intruder, unknown);

                    assertThat(response.status()).isEqualTo(404);
                    assertThat(response.code()).isEqualTo("SUBMISSION_NOT_FOUND");
                    assertSameBodyExceptInstance(response.json(), unknownResponse.json());
                    assertThat(response.body()).doesNotContain("onions");
                }
            }

            JsonNode list = intruder.get("/api/v1/submissions").json();
            assertThat(list.path("items").isEmpty()).isTrue();

            assertThat(status(jdbc, ready)).isEqualTo("ANALYSIS_READY");
            assertThat(status(jdbc, failed)).isEqualTo("FAILED");
            assertThat(jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, failed))
                    .isZero();
            assertThat(recipeCount(jdbc, ready)).isZero();
        }
    }

    private static void assertSameBodyExceptInstance(JsonNode a, JsonNode b) {
        for (String member : List.of("type", "title", "status", "detail", "code")) {
            assertThat(a.path(member)).as(member).isEqualTo(b.path(member));
        }
        assertThat(a.size()).isEqualTo(b.size());
    }
}
