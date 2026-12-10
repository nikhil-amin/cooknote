package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Helpers for submission integration tests: users, submissions and direct database reads. */
public final class SubmissionTestSupport {

    public static final String PASSWORD = "simmering-tomatoes-42";

    /** A text the fake analyzer turns into a valid draft. */
    public static final String RECIPE = "I take two onions and three tomatoes, chop them finely. Heat some oil, add"
            + " mustard seeds and curry leaves. Then add onions and cook until golden. Add tomatoes, turmeric,"
            + " chilli powder and salt. Cook until soft. Add paneer and cook for five more minutes.";

    private SubmissionTestSupport() {}

    /** A new account, signed in on the returned client. */
    public static ApiClient newUser(int port, String prefix) {
        ApiClient client = new ApiClient(port);
        assertThat(client.register(ApiClient.uniqueUsername(prefix), PASSWORD).status())
                .isEqualTo(201);
        return client;
    }

    /** A second signed-in client for the same account. */
    public static ApiClient sameUser(int port, JdbcTemplate jdbc, UUID userId) {
        String username = jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, userId);
        ApiClient client = new ApiClient(port);
        assertThat(client.login(username, PASSWORD).status()).isEqualTo(200);
        return client;
    }

    public static UUID submit(ApiClient client, String text) {
        Response response = client.post("/api/v1/submissions", Map.of("text", text));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return UUID.fromString(response.json().path("id").asString());
    }

    public static Response get(ApiClient client, UUID id) {
        return client.get("/api/v1/submissions/" + id);
    }

    public static String status(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForObject("SELECT status FROM submission WHERE id = ?", String.class, id);
    }

    public static String originalText(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForObject("SELECT original_text FROM submission WHERE id = ?", String.class, id);
    }

    public static UUID ownerOf(JdbcTemplate jdbc, UUID submissionId) {
        return jdbc.queryForObject("SELECT owner_id FROM submission WHERE id = ?", UUID.class, submissionId);
    }

    public static int attemptCount(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForObject("SELECT count(*) FROM analysis_attempt WHERE submission_id = ?", Integer.class, id);
    }

    public static int recipeCount(JdbcTemplate jdbc, UUID submissionId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM recipe WHERE source_submission_id = ?", Integer.class, submissionId);
    }

    /** The reviewed draft of the FR-AI-01 example as a save body. */
    public static String saveBody(String name) {
        return """
                {"name": "%s", "classification": "VEG",
                 "ingredients": [{"name": "onions", "quantity": "two", "unit": null},
                                 {"name": "paneer", "quantity": "200", "unit": "g"}],
                 "steps": ["Chop the onions.", "Add paneer."],
                 "prepMinutes": null, "cookMinutes": 20, "servings": null,
                 "notes": ["A note that is never saved."]}
                """.formatted(name);
    }
}
