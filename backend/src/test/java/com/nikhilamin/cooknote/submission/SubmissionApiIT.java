package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.method;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.submit;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Add, get and list (010 contracts/submissions-api.md; FR-001 to FR-006, FR-020). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SubmissionApiIT {

    private static final String EMOJI = "🍅";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    // --- Add and get ------------------------------------------------------------------------

    @Test
    void addingStoresTheThreeTextsAndAnswersPending() {
        try (ApiClient client = newUser(port, "Submitter")) {
            Response response = client.post("/api/v1/submissions", entry("Dal", "1 cup dal", "Boil it."));

            assertThat(response.status()).isEqualTo(201);
            String id = response.json().path("id").asString();
            assertThat(response.header("Location")).contains("/api/v1/submissions/" + id);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(SubmissionTestSupport.status(jdbc, UUID.fromString(id))).isEqualTo("PENDING_ANALYSIS");
            assertThat(SubmissionTestSupport.attemptCount(jdbc, UUID.fromString(id)))
                    .as("no analysis before the texts are stored")
                    .isZero();
        }
    }

    @Test
    void textsAreStoredExactlyIncludingSurroundingWhitespace() {
        String title = "  My " + EMOJI + " dal  ";
        String ingredients = "\n2 onions \r\n  salt\n";
        String text = "  \n\tLine one,  spaced \r\nLine two " + EMOJI + "\n\n  ";
        try (ApiClient client = newUser(port, "Exact")) {
            UUID id = submit(client, title, ingredients, text);

            assertThat(method(jdbc, id)).isEqualTo(text);
            JsonNode json = get(client, id).json();
            assertThat(json.path("title").asString()).isEqualTo(title);
            assertThat(json.path("ingredients").asString()).isEqualTo(ingredients);
            assertThat(json.path("method").asString()).isEqualTo(text);
        }
    }

    @Test
    void getReturnsTheSubmissionResponseShape() {
        try (ApiClient client = newUser(port, "Shape")) {
            UUID id = submit(client, RECIPE);

            Response response = get(client, id);

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            JsonNode json = response.json();
            assertThat(json.path("id").asString()).isEqualTo(id.toString());
            assertThat(json.path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(json.path("method").asString()).isEqualTo(RECIPE);
            assertThat(json.path("version").asInt()).isZero();
            assertThat(json.path("editable").asBoolean()).isTrue();
            assertThat(json.path("submittedAt").asString()).isNotBlank();
            assertThat(json.path("statusChangedAt").asString()).isNotBlank();
            for (String member : List.of("photo", "lockReason", "failure", "retry", "recipeId")) {
                assertThat(json.has(member)).as(member + " present").isTrue();
                assertThat(json.get(member).isNull()).as(member + " null").isTrue();
            }
            assertThat(json.has("draft")).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "  \n\t \r\n "})
    void blankFieldsAreAllRequired(String blank) {
        try (ApiClient client = newUser(port, "Blank")) {
            assertFieldErrors(
                    client.post("/api/v1/submissions", entry(blank, blank, blank)),
                    "title:REQUIRED",
                    "ingredients:REQUIRED",
                    "method:REQUIRED");
            assertNoSubmissions(client);
        }
    }

    @Test
    void missingFieldsAreRequired() {
        try (ApiClient client = newUser(port, "Missing")) {
            assertFieldErrors(
                    client.post("/api/v1/submissions", Map.of()),
                    "title:REQUIRED",
                    "ingredients:REQUIRED",
                    "method:REQUIRED");
            assertFieldErrors(
                    client.post("/api/v1/submissions", "{\"title\": \"T\", \"ingredients\": null}"),
                    "ingredients:REQUIRED",
                    "method:REQUIRED");
            assertNoSubmissions(client);
        }
    }

    @Test
    void limitsCountCodePoints() {
        try (ApiClient client = newUser(port, "Long")) {
            assertFieldErrors(
                    client.post(
                            "/api/v1/submissions", entry(EMOJI.repeat(201), "a".repeat(5_001), EMOJI.repeat(10_001))),
                    "title:TOO_LONG",
                    "ingredients:TOO_LONG",
                    "method:TOO_LONG",
                    "entry:TOO_LONG");
            assertNoSubmissions(client);

            // Each field at its own limit, within the total of 12,000 (012 FR-009).
            submit(client, EMOJI.repeat(200), EMOJI.repeat(5_000), EMOJI.repeat(6_800));
            UUID id = submit(client, EMOJI.repeat(200), EMOJI.repeat(1_800), EMOJI.repeat(10_000));
            assertThat(method(jdbc, id)).isEqualTo(EMOJI.repeat(10_000));
        }
    }

    @Test
    void nulCharacterIsRefused() {
        try (ApiClient client = newUser(port, "Nul")) {
            assertFieldErrors(
                    client.post("/api/v1/submissions", entry("Dal", "salt", "Chop\u0000onions")),
                    "method:TEXT_INVALID");
            assertNoSubmissions(client);
        }
    }

    @Test
    void theSaveEndpointIsGone() {
        try (ApiClient client = newUser(port, "Saver")) {
            UUID id = submit(client, RECIPE);

            Response response = client.post("/api/v1/submissions/" + id + "/recipe", Map.of("name", "Mine"));

            assertThat(response.status()).isEqualTo(404);
        }
    }

    @Test
    void signedOutRequestsAre401() {
        try (ApiClient client = new ApiClient(port)) {
            Response submit = client.post("/api/v1/submissions", entry("Dal", "dal", "Boil."));
            assertThat(submit.status()).isEqualTo(401);
            assertThat(submit.code()).isEqualTo("NOT_AUTHENTICATED");
            assertThat(client.get("/api/v1/submissions").status()).isEqualTo(401);
            assertThat(client.get("/api/v1/submissions/" + UUID.randomUUID()).status())
                    .isEqualTo(401);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "123", "6F1C0000-0000-0000-0000-00000000000Z"})
    void unknownOrMalformedIdsAre404(String id) {
        try (ApiClient client = newUser(port, "Unknown")) {
            Response response = client.get("/api/v1/submissions/" + id);
            assertThat(response.status()).isEqualTo(404);
            assertThat(response.code()).isEqualTo("SUBMISSION_NOT_FOUND");
            assertThat(get(client, UUID.randomUUID()).code()).isEqualTo("SUBMISSION_NOT_FOUND");
        }
    }

    // --- List (FR-020) ----------------------------------------------------------------------

    @Test
    void listShowsOnlyTheOwnersUnfinishedEntriesNewestFirst() {
        try (ApiClient owner = newUser(port, "Lister");
                ApiClient other = newUser(port, "Other")) {
            UUID pending = submit(owner, "pending " + RECIPE);
            UUID processing = submit(owner, "processing " + RECIPE);
            UUID failed = submit(owner, "failed " + RECIPE);
            UUID saved = submit(owner, "saved " + RECIPE);
            UUID othersSubmission = submit(other, "others " + RECIPE);
            setStatuses(pending, processing, failed, saved);

            JsonNode page = owner.get("/api/v1/submissions").json();

            assertThat(ids(page)).containsExactly(failed, processing, pending);
            assertThat(ids(page)).doesNotContain(saved, othersSubmission);
            assertThat(page.path("items").get(0).path("status").asString()).isEqualTo("FAILED");
            assertThat(page.path("items").get(1).path("status").asString()).isEqualTo("PROCESSING");
            assertThat(page.path("items").get(2).path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(page.path("items").get(0).path("title").asString()).isEqualTo(SubmissionTestSupport.TITLE);
            assertThat(page.path("items").get(0).path("photo").isNull()).isTrue();
            assertThat(page.path("items").get(0).path("submittedAt").asString()).isNotBlank();
            assertThat(page.path("page").asInt()).isZero();
            assertThat(page.path("size").asInt()).isEqualTo(20);
            assertThat(page.path("hasMore").asBoolean()).isFalse();
        }
    }

    @Test
    void emptyListForANewUser() {
        try (ApiClient client = newUser(port, "Empty")) {
            JsonNode page = client.get("/api/v1/submissions").json();

            assertThat(page.path("items").isEmpty()).isTrue();
            assertThat(page.path("hasMore").asBoolean()).isFalse();
        }
    }

    @Test
    void anOldEntryIsListedByTheStartOfItsMethod() {
        try (ApiClient client = newUser(port, "Preview")) {
            String exact = "b".repeat(120);
            insertOldEntry(client, "a".repeat(130), 3);
            insertOldEntry(client, EMOJI.repeat(125), 2);
            insertOldEntry(client, exact, 1);

            JsonNode items = client.get("/api/v1/submissions").json().path("items");

            assertThat(items.get(0).path("title").asString()).isEqualTo(exact);
            assertThat(items.get(1).path("title").asString()).isEqualTo(EMOJI.repeat(120) + "…");
            assertThat(items.get(2).path("title").asString()).isEqualTo("a".repeat(120) + "…");
        }
    }

    @Test
    void pagesComeFromTheServer() {
        try (ApiClient client = newUser(port, "Pager")) {
            UUID first = submit(client, "one " + RECIPE);
            UUID second = submit(client, "two " + RECIPE);
            UUID third = submit(client, "three " + RECIPE);

            JsonNode page0 = client.get("/api/v1/submissions?page=0&size=2").json();
            JsonNode page1 = client.get("/api/v1/submissions?page=1&size=2").json();

            assertThat(ids(page0)).containsExactly(third, second);
            assertThat(page0.path("hasMore").asBoolean()).isTrue();
            assertThat(ids(page1)).containsExactly(first);
            assertThat(page1.path("hasMore").asBoolean()).isFalse();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=51", "size=0", "page=-1"})
    void outOfRangePagingIs400(String query) {
        try (ApiClient client = newUser(port, "Paging")) {
            Response response = client.get("/api/v1/submissions?" + query);

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        }
    }

    // --- Helpers ----------------------------------------------------------------------------

    private static Map<String, String> entry(String title, String ingredients, String method) {
        return Map.of("title", title, "ingredients", ingredients, "method", method);
    }

    /** An entry from before feature 010, with one text, submitted {@code minutesAgo}. */
    private void insertOldEntry(ApiClient client, String text, int minutesAgo) {
        UUID existing = submit(client, RECIPE);
        jdbc.update("""
                INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                        status_changed_at, next_attempt_trigger)
                SELECT gen_random_uuid(), owner_id, ?, gen_random_uuid(), 'PENDING_ANALYSIS',
                       now() - make_interval(mins => ?), now(), 'SUBMISSION'
                  FROM submission WHERE id = ?
                """, text, minutesAgo, existing);
        jdbc.update("DELETE FROM submission WHERE id = ?", existing);
    }

    private void setStatuses(UUID pending, UUID processing, UUID failed, UUID saved) {
        // Distinct, ordered submission times; statuses set directly so no worker is involved.
        UUID[] ordered = {pending, processing, failed, saved};
        for (int i = 0; i < ordered.length; i++) {
            jdbc.update(
                    "UPDATE submission SET created_at = now() - make_interval(mins => ?) WHERE id = ?",
                    10 - i,
                    ordered[i]);
        }
        jdbc.update(
                "UPDATE submission SET status = 'PROCESSING', lease_expires_at = now() + interval '1 hour' WHERE id = ?",
                processing);
        jdbc.update(
                "UPDATE submission SET status = 'FAILED', last_failed_at = now(), last_failure_category = 'PROVIDER_ERROR'"
                        + " WHERE id = ?",
                failed);
        jdbc.update("UPDATE submission SET status = 'SAVED' WHERE id = ?", saved);
    }

    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    /** Each expected error is {@code field:CODE}; all of them are reported together. */
    private static void assertFieldErrors(Response response, String... expected) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        List<String> errors = new ArrayList<>();
        response.json()
                .path("errors")
                .forEach(error -> errors.add(error.path("field").asString() + ":"
                        + error.path("code").asString()));
        assertThat(errors).containsExactlyInAnyOrder(expected);
    }

    private static void assertNoSubmissions(ApiClient client) {
        assertThat(client.get("/api/v1/submissions").json().path("items").isEmpty())
                .as("no submission created")
                .isTrue();
    }

    @Test
    void moreThanTwelveThousandCharactersInTotalIsRefused() {
        try (ApiClient client = SubmissionTestSupport.newUser(port, "Wordy")) {
            var response = client.post(
                    "/api/v1/submissions",
                    java.util.Map.of("title", "Long", "ingredients", "i".repeat(5_000), "method", "m".repeat(7_000)));

            assertThat(response.status()).isEqualTo(400);
            assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
            assertThat(response.json().path("errors").get(0).path("field").asString())
                    .isEqualTo("entry");
        }
    }
}
