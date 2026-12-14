package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;

/** Helpers for submission integration tests: users, submissions and direct database reads. */
public final class SubmissionTestSupport {

    public static final String PASSWORD = "simmering-tomatoes-42";

    public static final String TITLE = "Paneer tomato curry";

    public static final String INGREDIENTS = "2 onions\n3 tomatoes\n200g paneer\nsalt to taste";

    /** A method the simulated provider turns into a valid recipe, also as the only text of an old entry. */
    public static final String RECIPE = "I take two onions and three tomatoes, chop them finely. Heat some oil, add"
            + " mustard seeds and curry leaves. Then add onions and cook until golden. Add tomatoes, turmeric,"
            + " chilli powder and salt. Cook until soft. Add paneer and cook for five more minutes.";

    private SubmissionTestSupport() {}

    /** The analyzer as the worker takes it, for tests that build a worker by hand. */
    public static ObjectProvider<RecipeAnalyzer> provider(RecipeAnalyzer analyzer) {
        return new StaticListableBeanFactory(Map.of("analyzer", analyzer)).getBeanProvider(RecipeAnalyzer.class);
    }

    /**
     * The text with a random line, so that a {@code #sim:…-once} line fails once in this test: the
     * simulated provider, shared by the whole run, fails the first request it has not seen before.
     */
    public static String unique(String text) {
        return text + "\nMarker " + UUID.randomUUID() + ".";
    }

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

    /** An entry with the given method and the usual title and ingredients. */
    public static UUID submit(ApiClient client, String method) {
        return submit(client, TITLE, INGREDIENTS, method);
    }

    public static UUID submit(ApiClient client, String title, String ingredients, String method) {
        Response response = client.post(
                "/api/v1/submissions", Map.of("title", title, "ingredients", ingredients, "method", method));
        assertThat(response.status()).as(response.body()).isEqualTo(201);
        return UUID.fromString(response.json().path("id").asString());
    }

    public static Response get(ApiClient client, UUID id) {
        return client.get("/api/v1/submissions/" + id);
    }

    public static String status(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForObject("SELECT status FROM submission WHERE id = ?", String.class, id);
    }

    /** Runs the worker until this entry is no longer waiting; other tests may have queued some. */
    public static void runAnalysis(JdbcTemplate jdbc, AnalysisWorker worker, UUID id) {
        for (int i = 0; i < 50 && "PENDING_ANALYSIS".equals(status(jdbc, id)); i++) {
            worker.runOnce();
        }
    }

    /** The ID of the recipe made from this entry. */
    public static UUID recipeIdOf(JdbcTemplate jdbc, UUID submissionId) {
        return jdbc.queryForObject("SELECT id FROM recipe WHERE source_submission_id = ?", UUID.class, submissionId);
    }

    public static String method(JdbcTemplate jdbc, UUID id) {
        return jdbc.queryForObject("SELECT method_text FROM submission WHERE id = ?", String.class, id);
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
}
