package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The database keeps the texts of an entry unchanged while it is being analysed or saved, and its
 * owner and reserved recipe ID always (010 research R1, data-model.md).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class SubmissionGuardTriggerIT {

    private static final List<String> TEXT_COLUMNS = List.of("title", "ingredients_text", "method_text");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID entry(ApiClient client, String status) {
        UUID id = submit(client, "Chop two onions.");
        // Each status with the columns the table requires for it.
        switch (status) {
            case "PROCESSING" ->
                jdbc.update(
                        "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour'"
                                + " WHERE id = ?",
                        id);
            case "FAILED" ->
                jdbc.update(
                        "UPDATE submission SET status = 'FAILED', last_failed_at = now(),"
                                + " last_failure_category = 'PROVIDER_ERROR' WHERE id = ?",
                        id);
            default -> jdbc.update("UPDATE submission SET status = ? WHERE id = ?", status, id);
        }
        return id;
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING_ANALYSIS", "FAILED"})
    void textsCanChangeWhileWaitingOrFailed(String status) {
        try (ApiClient client = newUser(port, "Editor")) {
            UUID id = entry(client, status);

            for (String column : TEXT_COLUMNS) {
                assertThat(jdbc.update("UPDATE submission SET " + column + " = 'changed' WHERE id = ?", id))
                        .isEqualTo(1);
            }
            jdbc.update("DELETE FROM submission WHERE id = ?", id);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "SAVED"})
    void textsCannotChangeWhileAnalysedOrSaved(String status) {
        try (ApiClient client = newUser(port, "Locked")) {
            UUID id = entry(client, status);

            for (String column : TEXT_COLUMNS) {
                assertThatThrownBy(
                                () -> jdbc.update("UPDATE submission SET " + column + " = 'changed' WHERE id = ?", id))
                        .hasMessageContaining("submission texts cannot change while " + status);
            }
            jdbc.update("DELETE FROM submission WHERE id = ?", id);
        }
    }

    @Test
    void ownerAndReservedRecipeIdNeverChange() {
        try (ApiClient client = newUser(port, "Fixed")) {
            UUID id = entry(client, "FAILED");

            assertThatThrownBy(() ->
                            jdbc.update("UPDATE submission SET planned_recipe_id = gen_random_uuid() WHERE id = ?", id))
                    .hasMessageContaining("submission.planned_recipe_id is immutable");
            assertThatThrownBy(() -> jdbc.update("UPDATE submission SET owner_id = gen_random_uuid() WHERE id = ?", id))
                    .hasMessageContaining("submission.owner_id is immutable");
            jdbc.update("DELETE FROM submission WHERE id = ?", id);
        }
    }
}
