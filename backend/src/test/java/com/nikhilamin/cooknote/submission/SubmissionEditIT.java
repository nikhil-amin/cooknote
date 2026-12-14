package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.attemptCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeIdOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.photo.PhotoTestSupport;
import com.nikhilamin.cooknote.photo.PhotoTestSupport.Part;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Editing an unfinished entry (FR-012 to FR-016; 010 contracts/submissions-api.md "PUT"). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class SubmissionEditIT {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    private static String body(String title, int version) {
        ObjectNode body = JSON.createObjectNode();
        body.put("title", title);
        body.put("ingredients", "1 cup dal");
        body.put("method", "Boil for 10 minutes.");
        body.put("version", version);
        return body.toString();
    }

    private Response edit(ApiClient client, UUID id, String body) {
        return PhotoTestSupport.multipart(client, "PUT", "/api/v1/submissions/" + id, Part.json("entry", body));
    }

    private UUID failed(ApiClient client, String mode) {
        UUID id = submit(client, RECIPE + "\n#fake:" + mode);
        worker.runOnce();
        assertThat(status(jdbc, id)).isEqualTo("FAILED");
        return id;
    }

    private int retryCount(UUID id) {
        return jdbc.queryForObject("SELECT retry_count FROM submission WHERE id = ?", Integer.class, id);
    }

    @Test
    void aWaitingEntryStaysWaitingAndTheNewTextIsAnalysed() {
        try (ApiClient client = newUser(port, "Editor")) {
            UUID id = submit(client, RECIPE);

            Response response = edit(client, id, body("Better dal", 0));

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(response.json().path("version").asInt()).isEqualTo(1);
            assertThat(response.json().path("title").asString()).isEqualTo("Better dal");
            assertThat(retryCount(id)).isZero();

            worker.runOnce();
            assertThat(jdbc.queryForObject("SELECT name FROM recipe WHERE id = ?", String.class, recipeIdOf(jdbc, id)))
                    .isEqualTo("Better dal");
        }
    }

    @Test
    void savingAFailedEntryQueuesItAgainAtOnceAndUsesARetry() {
        try (ApiClient client = newUser(port, "Fixer")) {
            UUID id = failed(client, "provider-error");

            Response response = edit(client, id, body("Fixed dal", 0));

            assertThat(response.status()).as(response.body()).isEqualTo(200);
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(retryCount(id)).isEqualTo(1);
            worker.runOnce();
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(jdbc.queryForObject(
                            "SELECT trigger FROM analysis_attempt WHERE submission_id = ? AND attempt_no = 2",
                            String.class,
                            id))
                    .isEqualTo("OWNER_RETRY");
        }
    }

    @Test
    void atTheRetryLimitAnEditIsRefused() {
        try (ApiClient client = newUser(port, "Spent")) {
            UUID id = failed(client, "provider-error");
            jdbc.update("UPDATE submission SET retry_count = 5 WHERE id = ?", id);

            Response response = edit(client, id, body("Too late", 0));

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.code()).isEqualTo("RETRY_LIMIT_REACHED");
            assertThat(status(jdbc, id)).isEqualTo("FAILED");
        }
    }

    @Test
    void anEntryBeingAnalysedOrSavedIsRefused() {
        try (ApiClient client = newUser(port, "Late")) {
            UUID processing = submit(client, RECIPE);
            jdbc.update(
                    "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour'"
                            + " WHERE id = ?",
                    processing);
            UUID saved = submit(client, RECIPE);
            worker.runOnce();

            Response locked = edit(client, processing, body("No", 0));
            Response done = edit(client, saved, body("No", 0));

            assertThat(locked.status()).isEqualTo(409);
            assertThat(locked.code()).isEqualTo("SUBMISSION_LOCKED");
            assertThat(locked.json().path("currentStatus").asString()).isEqualTo("PROCESSING");
            assertThat(done.status()).isEqualTo(409);
            assertThat(done.code()).isEqualTo("SUBMISSION_ALREADY_SAVED");
            assertThat(done.json().path("recipeId").asString())
                    .isEqualTo(recipeIdOf(jdbc, saved).toString());
            jdbc.update("DELETE FROM submission WHERE id = ?", processing);
        }
    }

    @Test
    void aStaleVersionChangesNothing() {
        try (ApiClient client = newUser(port, "Stale")) {
            UUID id = submit(client, RECIPE);
            assertThat(edit(client, id, body("First", 0)).status()).isEqualTo(200);

            Response response = edit(client, id, body("Second", 0));

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.code()).isEqualTo("SUBMISSION_VERSION_CONFLICT");
            assertThat(get(client, id).json().path("title").asString()).isEqualTo("First");
        }
    }

    @Test
    void fieldErrorsIncludeAMissingVersion() {
        try (ApiClient client = newUser(port, "Blank")) {
            UUID id = submit(client, RECIPE);

            Response response = edit(client, id, "{\"title\": \" \", \"ingredients\": \"x\", \"method\": \"y\"}");

            assertThat(response.status()).isEqualTo(400);
            List<String> errors = new ArrayList<>();
            response.json()
                    .path("errors")
                    .forEach(e -> errors.add(
                            e.path("field").asString() + ":" + e.path("code").asString()));
            assertThat(errors).containsExactlyInAnyOrder("title:REQUIRED", "version:REQUIRED");
            worker.runOnce();
        }
    }

    @Test
    void anotherUsersEntryIsNotFound() {
        try (ApiClient owner = newUser(port, "Owner");
                ApiClient intruder = newUser(port, "Intruder")) {
            UUID id = submit(owner, RECIPE);

            Response response = edit(intruder, id, body("Mine", 0));

            assertThat(response.status()).isEqualTo(404);
            assertThat(response.code()).isEqualTo("SUBMISSION_NOT_FOUND");
            assertThat(get(owner, id).json().path("title").asString()).isEqualTo(SubmissionTestSupport.TITLE);
            assertThat(attemptCount(jdbc, id)).isZero();
            worker.runOnce();
        }
    }

    @Test
    void anEditAboveTheTotalIsRefused() {
        try (ApiClient client = newUser(port, "Padder")) {
            UUID id = submit(client, RECIPE);
            ObjectNode body = (ObjectNode) JSON.readTree(body("Long", 0));
            body.put("ingredients", "i".repeat(5_000));
            body.put("method", "m".repeat(7_000));

            Response response = edit(client, id, body.toString());

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.json().path("errors").get(0).path("field").asString())
                    .isEqualTo("entry");
            worker.runOnce();
        }
    }

    @Test
    void anOlderEntryAboveTheTotalCanStillBeRetried() {
        try (ApiClient client = newUser(port, "Legacy")) {
            UUID id = submit(client, RECIPE);
            // Stored before the total limit existed: put there directly.
            jdbc.update(
                    "UPDATE submission SET ingredients_text = ?, method_text = ? WHERE id = ?",
                    "i".repeat(5_000),
                    "m".repeat(9_000),
                    id);
            jdbc.update(
                    "UPDATE submission SET status = 'FAILED', last_failed_at = now() - interval '1 hour',"
                            + " last_failure_category = 'TIMEOUT' WHERE id = ?",
                    id);

            assertThat(client.post("/api/v1/submissions/" + id + "/retry", null).status())
                    .isEqualTo(202);
            worker.runOnce();
        }
    }
}
