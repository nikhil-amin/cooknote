package com.nikhilamin.cooknote.submission;

import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.RECIPE;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.get;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.newUser;
import static com.nikhilamin.cooknote.submission.SubmissionTestSupport.originalText;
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

/** Submit, get and list (FR-001–FR-004, FR-020; spec US1 scenario 1, US3 scenarios 1–4). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class SubmissionApiIT {

    private static final String EMOJI = "🍅";

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    // --- Submit and get ---------------------------------------------------------------------

    @Test
    void submitStoresTheTextAndAnswersPending() {
        try (ApiClient client = newUser(port, "Submitter")) {
            Response response = client.post("/api/v1/submissions", Map.of("text", RECIPE));

            assertThat(response.status()).isEqualTo(201);
            String id = response.json().path("id").asString();
            assertThat(response.header("Location")).contains("/api/v1/submissions/" + id);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(response.json().path("status").asString()).isEqualTo("PENDING_ANALYSIS");
            assertThat(SubmissionTestSupport.status(jdbc, UUID.fromString(id))).isEqualTo("PENDING_ANALYSIS");
            assertThat(SubmissionTestSupport.attemptCount(jdbc, UUID.fromString(id)))
                    .as("no analysis before the text is stored")
                    .isZero();
        }
    }

    @Test
    void textIsStoredByteForByteIncludingSurroundingWhitespace() {
        String text = "  \n\tLine one,  spaced \r\nLine two " + EMOJI + "\n\n  ";
        try (ApiClient client = newUser(port, "Exact")) {
            UUID id = submit(client, text);

            assertThat(originalText(jdbc, id)).isEqualTo(text);
            assertThat(get(client, id).json().path("originalText").asString()).isEqualTo(text);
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
            assertThat(json.path("originalText").asString()).isEqualTo(RECIPE);
            assertThat(json.path("submittedAt").asString()).isNotBlank();
            assertThat(json.path("statusChangedAt").asString()).isNotBlank();
            for (String member : List.of("failure", "retry", "draft", "recipeId")) {
                assertThat(json.has(member)).as(member + " present").isTrue();
                assertThat(json.get(member).isNull()).as(member + " null").isTrue();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "  \n\t \r\n "})
    void blankTextIsRequired(String text) {
        try (ApiClient client = newUser(port, "Blank")) {
            assertFieldError(client.post("/api/v1/submissions", Map.of("text", text)), "REQUIRED");
            assertNoSubmissions(client);
        }
    }

    @Test
    void missingTextIsRequired() {
        try (ApiClient client = newUser(port, "Missing")) {
            assertFieldError(client.post("/api/v1/submissions", Map.of()), "REQUIRED");
            assertFieldError(client.post("/api/v1/submissions", "{\"text\": null}"), "REQUIRED");
            assertNoSubmissions(client);
        }
    }

    @Test
    void textLimitCountsCodePoints() {
        try (ApiClient client = newUser(port, "Long")) {
            assertFieldError(client.post("/api/v1/submissions", Map.of("text", "a".repeat(10_001))), "TEXT_TOO_LONG");
            assertFieldError(client.post("/api/v1/submissions", Map.of("text", EMOJI.repeat(10_001))), "TEXT_TOO_LONG");
            assertNoSubmissions(client);

            UUID tenThousandEmoji = submit(client, EMOJI.repeat(10_000));
            assertThat(originalText(jdbc, tenThousandEmoji)).isEqualTo(EMOJI.repeat(10_000));
            assertThat(submit(client, "a".repeat(10_000))).isNotNull();
        }
    }

    @Test
    void nulCharacterIsRefused() {
        try (ApiClient client = newUser(port, "Nul")) {
            assertFieldError(client.post("/api/v1/submissions", Map.of("text", "Chop\u0000onions")), "TEXT_INVALID");
            assertNoSubmissions(client);
        }
    }

    @Test
    void signedOutRequestsAre401() {
        try (ApiClient client = new ApiClient(port)) {
            Response submit = client.post("/api/v1/submissions", Map.of("text", RECIPE));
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
    void listShowsOnlyTheOwnersOpenSubmissionsNewestFirst() {
        try (ApiClient owner = newUser(port, "Lister");
                ApiClient other = newUser(port, "Other")) {
            UUID pending = submit(owner, "pending " + RECIPE);
            UUID processing = submit(owner, "processing " + RECIPE);
            UUID failed = submit(owner, "failed " + RECIPE);
            UUID ready = submit(owner, "ready " + RECIPE);
            UUID saved = submit(owner, "saved " + RECIPE);
            UUID othersSubmission = submit(other, "others " + RECIPE);
            setStatuses(pending, processing, failed, ready, saved);

            JsonNode page = owner.get("/api/v1/submissions").json();

            assertThat(ids(page)).containsExactly(ready, failed, processing, pending);
            assertThat(ids(page)).doesNotContain(saved, othersSubmission);
            assertThat(page.path("items").get(0).path("status").asString()).isEqualTo("ANALYSIS_READY");
            assertThat(page.path("items").get(1).path("status").asString()).isEqualTo("FAILED");
            assertThat(page.path("items").get(2).path("status").asString()).isEqualTo("PROCESSING");
            assertThat(page.path("items").get(3).path("status").asString()).isEqualTo("PENDING_ANALYSIS");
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
    void previewIsCutAt120CodePointsWithAnEllipsis() {
        try (ApiClient client = newUser(port, "Preview")) {
            String exact = "b".repeat(120);
            submit(client, "a".repeat(130));
            submit(client, EMOJI.repeat(125));
            submit(client, exact);

            JsonNode items = client.get("/api/v1/submissions").json().path("items");

            assertThat(items.get(0).path("textPreview").asString()).isEqualTo(exact);
            assertThat(items.get(1).path("textPreview").asString()).isEqualTo(EMOJI.repeat(120) + "…");
            assertThat(items.get(2).path("textPreview").asString()).isEqualTo("a".repeat(120) + "…");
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

    private void setStatuses(UUID pending, UUID processing, UUID failed, UUID ready, UUID saved) {
        // Distinct, ordered submission times; statuses set directly so no worker is involved.
        UUID[] ordered = {pending, processing, failed, ready, saved};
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
        String draft = "{\"name\":\"n\",\"classification\":\"VEG\",\"ingredients\":[],\"steps\":[\"s\"],"
                + "\"prepMinutes\":null,\"cookMinutes\":null,\"servings\":null,\"notes\":[]}";
        jdbc.update(
                "UPDATE submission SET status = 'ANALYSIS_READY', draft = CAST(? AS jsonb) WHERE id = ?", draft, ready);
        jdbc.update("UPDATE submission SET status = 'SAVED', draft = CAST(? AS jsonb) WHERE id = ?", draft, saved);
    }

    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    private static void assertFieldError(Response response, String code) {
        assertThat(response.status()).as(response.body()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        JsonNode error = response.json().path("errors").get(0);
        assertThat(error.path("field").asString()).isEqualTo("text");
        assertThat(error.path("code").asString()).isEqualTo(code);
    }

    private static void assertNoSubmissions(ApiClient client) {
        assertThat(client.get("/api/v1/submissions").json().path("items").isEmpty())
                .as("no submission created")
                .isTrue();
    }
}
