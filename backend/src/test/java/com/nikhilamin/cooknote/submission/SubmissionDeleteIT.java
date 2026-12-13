package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeIdOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.admin.AdminTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Deleting an unfinished entry (FR-017; 010 research R8). Its photo is in SubmissionPhotoIT. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class SubmissionDeleteIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    @Autowired
    private PasswordEncoder encoder;

    private static Response delete(ApiClient client, UUID id) {
        return client.delete("/api/v1/submissions/" + id);
    }

    private int rows(UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM submission WHERE id = ?", Integer.class, id);
    }

    @Test
    void waitingAndFailedEntriesAreDeletedWithTheirAttempts() {
        try (ApiClient client = newUser(port, "Deleter")) {
            UUID failed = submit(client, RECIPE + "\n#fake:provider-error");
            worker.runOnce();
            UUID pending = submit(client, RECIPE);

            assertThat(delete(client, pending).status()).isEqualTo(204);
            assertThat(delete(client, failed).status()).isEqualTo(204);

            for (UUID id : new UUID[] {pending, failed}) {
                assertThat(rows(id)).isZero();
                assertThat(attemptCount(jdbc, id)).isZero();
                assertThat(delete(client, id).status()).isEqualTo(404);
            }
        }
    }

    @Test
    void anEntryBeingAnalysedOrSavedIsKept() {
        try (ApiClient client = newUser(port, "Keeper")) {
            UUID processing = submit(client, RECIPE);
            jdbc.update(
                    "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour'"
                            + " WHERE id = ?",
                    processing);
            UUID saved = submit(client, RECIPE);
            worker.runOnce();

            Response locked = delete(client, processing);
            Response done = delete(client, saved);

            assertThat(locked.status()).isEqualTo(409);
            assertThat(locked.code()).isEqualTo("SUBMISSION_LOCKED");
            assertThat(status(jdbc, processing)).isEqualTo("PROCESSING");
            assertThat(done.status()).isEqualTo(409);
            assertThat(done.code()).isEqualTo("SUBMISSION_ALREADY_SAVED");
            assertThat(done.json().path("recipeId").asString())
                    .isEqualTo(recipeIdOf(jdbc, saved).toString());
            assertThat(rows(saved)).isEqualTo(1);
            jdbc.update("DELETE FROM submission WHERE id = ?", processing);
        }
    }

    @Test
    void anAdministratorCannotRetryADeletedEntry() {
        try (ApiClient client = newUser(port, "Withdrawer");
                ApiClient admin = AdminTestSupport.newAdmin(port, jdbc, encoder, "Retrier")) {
            UUID id = submit(client, RECIPE + "\n#fake:provider-error");
            worker.runOnce();
            assertThat(delete(client, id).status()).isEqualTo(204);

            Response retry = admin.post("/api/v1/admin/submissions/" + id + "/retry", null);

            assertThat(retry.status()).isEqualTo(404);
            assertThat(retry.code()).isEqualTo("SUBMISSION_NOT_FOUND");
        }
    }

    @Test
    void anotherUsersEntryIsNotFoundAndKept() {
        try (ApiClient owner = newUser(port, "Owner");
                ApiClient intruder = newUser(port, "Intruder")) {
            UUID id = submit(owner, RECIPE);

            Response response = delete(intruder, id);

            assertThat(response.status()).isEqualTo(404);
            assertThat(response.code()).isEqualTo("SUBMISSION_NOT_FOUND");
            assertThat(rows(id)).isEqualTo(1);
            worker.runOnce();
        }
    }
}
