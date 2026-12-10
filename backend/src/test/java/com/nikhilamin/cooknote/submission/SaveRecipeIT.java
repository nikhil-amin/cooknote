package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.originalText;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.ownerOf;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.recipeCount;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.saveBody;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.status;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Save Recipe (FR-022–FR-024, SC-004; spec US1 scenarios 7–11). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SaveRecipeIT {

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private AnalysisWorker worker;

    private UUID readySubmission(ApiClient client) {
        UUID id = submit(client, RECIPE);
        worker.runOnce();
        assertThat(status(jdbc, id)).isEqualTo("ANALYSIS_READY");
        return id;
    }

    private static Response save(ApiClient client, UUID id, String body) {
        return client.post("/api/v1/submissions/" + id + "/recipe", body);
    }

    @Test
    void noRecipeExistsUntilTheOwnerSaves() {
        try (ApiClient client = newUser(port, "Waiting")) {
            UUID id = readySubmission(client);

            assertThat(recipeCount(jdbc, id)).isZero();
        }
    }

    @Test
    void savesTheEditedValuesInOrder() {
        try (ApiClient client = newUser(port, "Saver")) {
            UUID id = readySubmission(client);
            String body = """
                    {"name": "  Mum's paneer curry  ", "classification": "VEG",
                     "ingredients": [{"name": " paneer ", "quantity": "200", "unit": "g"},
                                     {"name": "onions", "quantity": " two ", "unit": "  "},
                                     {"name": "salt", "quantity": "", "unit": null}],
                     "steps": ["  Heat the oil. ", "Add the onions.", "Add paneer."],
                     "prepMinutes": 0, "cookMinutes": 25, "servings": " Serves 4 ",
                     "notes": ["note-marker-never-saved"]}
                    """;

            Response response = save(client, id, body);

            assertThat(response.status()).as(response.body()).isEqualTo(201);
            UUID recipeId = UUID.fromString(response.json().path("recipeId").asString());
            JsonNode submission = response.json().path("submission");
            assertThat(submission.path("status").asString()).isEqualTo("SAVED");
            assertThat(submission.path("recipeId").asString()).isEqualTo(recipeId.toString());
            assertThat(submission.path("draft").isNull()).isTrue();
            assertThat(status(jdbc, id)).isEqualTo("SAVED");
            assertThat(originalText(jdbc, id)).isEqualTo(RECIPE);

            Map<String, Object> recipe = jdbc.queryForMap("SELECT * FROM recipe WHERE id = ?", recipeId);
            assertThat(recipe.get("owner_id")).isEqualTo(ownerOf(jdbc, id));
            assertThat(recipe.get("source_submission_id")).isEqualTo(id);
            assertThat(recipe.get("name")).isEqualTo("Mum's paneer curry");
            assertThat(recipe.get("classification")).isEqualTo("VEG");
            assertThat(recipe.get("prep_minutes")).isEqualTo(0);
            assertThat(recipe.get("cook_minutes")).isEqualTo(25);
            assertThat(recipe.get("servings")).isEqualTo("Serves 4");
            assertThat(recipe.get("created_at")).isEqualTo(recipe.get("updated_at"));

            List<Map<String, Object>> ingredients = jdbc.queryForList(
                    "SELECT position, name, quantity, unit FROM recipe_ingredient WHERE recipe_id = ? ORDER BY position",
                    recipeId);
            assertThat(ingredients)
                    .extracting(row -> row.get("position") + "|" + row.get("name") + "|" + row.get("quantity") + "|"
                            + row.get("unit"))
                    .containsExactly("0|paneer|200|g", "1|onions|two|null", "2|salt|null|null");
            assertThat(jdbc.queryForList(
                            "SELECT text FROM recipe_step WHERE recipe_id = ? ORDER BY position",
                            String.class,
                            recipeId))
                    .containsExactly("Heat the oil.", "Add the onions.", "Add paneer.");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM recipe_step WHERE recipe_id = ? AND text LIKE '%note-marker%'",
                            Integer.class, recipeId))
                    .as("notes are never saved")
                    .isZero();
        }
    }

    @Test
    void emptyOptionalFieldsStillSave() {
        try (ApiClient client = newUser(port, "Optional")) {
            UUID id = readySubmission(client);
            String body = """
                    {"name": "Dal", "classification": "NON_VEG",
                     "ingredients": [{"name": "dal", "quantity": null, "unit": null}],
                     "steps": ["Cook."], "prepMinutes": null, "cookMinutes": null, "servings": ""}
                    """;

            Response response = save(client, id, body);

            assertThat(response.status()).as(response.body()).isEqualTo(201);
            Map<String, Object> recipe = jdbc.queryForMap("SELECT * FROM recipe WHERE source_submission_id = ?", id);
            assertThat(recipe.get("prep_minutes")).isNull();
            assertThat(recipe.get("cook_minutes")).isNull();
            assertThat(recipe.get("servings")).isNull();
        }
    }

    static Stream<Arguments> invalidBodies() {
        String ok = saveBody("Paneer curry");
        return Stream.of(
                Arguments.of(ok.replace("\"Paneer curry\"", "\"  \""), "name", "REQUIRED"),
                Arguments.of(ok.replace("\"Paneer curry\"", "\"" + "x".repeat(201) + "\""), "name", "TOO_LONG"),
                Arguments.of(ok.replace("\"VEG\"", "\"VEGAN\""), "classification", "INVALID"),
                Arguments.of("""
                        {"name": "n", "classification": "VEG", "ingredients": [], "steps": ["s"],
                         "prepMinutes": null, "cookMinutes": null, "servings": null}""", "ingredients", "TOO_FEW"),
                Arguments.of(ok.replace("\"name\": \"paneer\"", "\"name\": \"\""), "ingredients[1].name", "REQUIRED"),
                Arguments.of(
                        ok.replace("\"steps\": [\"Chop the onions.\", \"Add paneer.\"]", "\"steps\": []"),
                        "steps",
                        "TOO_FEW"),
                Arguments.of(ok.replace("\"Add paneer.\"", "\" \""), "steps[1]", "REQUIRED"),
                Arguments.of(ok.replace("\"prepMinutes\": null", "\"prepMinutes\": -1"), "prepMinutes", "OUT_OF_RANGE"),
                Arguments.of(ok.replace("\"prepMinutes\": null", "\"prepMinutes\": 1.5"), "prepMinutes", "INVALID"),
                Arguments.of(ok.replace("\"cookMinutes\": 20", "\"cookMinutes\": \"ten\""), "cookMinutes", "INVALID"),
                Arguments.of(
                        ok.replace("\"cookMinutes\": 20", "\"cookMinutes\": 10081"), "cookMinutes", "OUT_OF_RANGE"));
    }

    @ParameterizedTest(name = "{1} {2}")
    @MethodSource("invalidBodies")
    void invalidFieldsAreRefusedAndNothingIsSaved(String body, String field, String code) {
        try (ApiClient client = newUser(port, "Invalid")) {
            UUID id = readySubmission(client);

            Response response = save(client, id, body);

            assertThat(response.status()).as(response.body()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            JsonNode errors = response.json().path("errors");
            boolean found = false;
            for (JsonNode error : errors) {
                found |= error.path("field").asString().equals(field)
                        && error.path("code").asString().equals(code);
            }
            assertThat(found).as("%s %s in %s", field, code, errors).isTrue();
            assertThat(status(jdbc, id)).isEqualTo("ANALYSIS_READY");
            assertThat(recipeCount(jdbc, id)).isZero();
        }
    }

    @Test
    void saveInTheWrongStatusIsAConflict() {
        try (ApiClient client = newUser(port, "Early")) {
            UUID pending = submit(client, RECIPE);
            Response pendingSave = save(client, pending, saveBody("x"));
            assertThat(pendingSave.status()).isEqualTo(409);
            assertThat(pendingSave.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");
            assertThat(pendingSave.json().path("currentStatus").asString()).isEqualTo("PENDING_ANALYSIS");
            // The RFC 9457 status member keeps the HTTP status.
            assertThat(pendingSave.json().path("status").asInt()).isEqualTo(409);

            jdbc.update(
                    "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour'"
                            + " WHERE id = ?",
                    pending);
            assertThat(save(client, pending, saveBody("x"))
                            .json()
                            .path("currentStatus")
                            .asString())
                    .isEqualTo("PROCESSING");
            jdbc.update(
                    "UPDATE submission SET status = 'FAILED', lease_expires_at = NULL, last_failed_at = now(),"
                            + " last_failure_category = 'TIMEOUT' WHERE id = ?",
                    pending);
            Response failedSave = save(client, pending, saveBody("x"));
            assertThat(failedSave.code()).isEqualTo("SUBMISSION_STATUS_CONFLICT");
            assertThat(failedSave.json().path("currentStatus").asString()).isEqualTo("FAILED");
            assertThat(recipeCount(jdbc, pending)).isZero();
        }
    }

    @Test
    void secondSaveIsRefusedWithTheExistingRecipe() {
        try (ApiClient client = newUser(port, "Twice")) {
            UUID id = readySubmission(client);
            String recipeId =
                    save(client, id, saveBody("First")).json().path("recipeId").asString();

            Response again = save(client, id, saveBody("Second"));

            assertThat(again.status()).isEqualTo(409);
            assertThat(again.code()).isEqualTo("SUBMISSION_ALREADY_SAVED");
            assertThat(again.json().path("recipeId").asString()).isEqualTo(recipeId);
            assertThat(recipeCount(jdbc, id)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT name FROM recipe WHERE id = ?::uuid", String.class, recipeId))
                    .isEqualTo("First");
        }
    }

    @Test
    void twoParallelSavesCreateExactlyOneRecipe() throws Exception {
        try (ApiClient first = newUser(port, "Racer")) {
            UUID id = readySubmission(first);
            try (ApiClient second = SubmissionTestSupport.sameUser(port, jdbc, ownerOf(jdbc, id))) {
                first.get("/api/v1/session");
                second.get("/api/v1/session");
                CountDownLatch go = new CountDownLatch(1);
                List<Integer> statuses;
                try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                    Future<Response> a = pool.submit(() -> {
                        go.await();
                        return save(first, id, saveBody("A"));
                    });
                    Future<Response> b = pool.submit(() -> {
                        go.await();
                        return save(second, id, saveBody("B"));
                    });
                    go.countDown();
                    statuses = List.of(
                            a.get(30, TimeUnit.SECONDS).status(),
                            b.get(30, TimeUnit.SECONDS).status());
                }

                assertThat(statuses).containsExactlyInAnyOrder(201, 409);
                assertThat(recipeCount(jdbc, id)).isEqualTo(1);
            }
        }
    }
}
