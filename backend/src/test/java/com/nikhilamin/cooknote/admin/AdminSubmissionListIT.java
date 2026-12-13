package com.nikhilamin.cooknote.admin;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.account.ApiClient.Response;
import com.nikhilamin.cooknote.recipe.RecipeTestSupport;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.JsonNode;

/**
 * The administrator's lists by status (FR-011, FR-012; research R8). The rows of this test are
 * dated far in the future, so they head every list whatever other tests left behind.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestcontainer.class)
class AdminSubmissionListIT {

    private static final String PATH = "/api/v1/admin/submissions";
    private static final Instant FUTURE = Instant.parse("2100-01-01T00:00:00Z");
    private static final List<String> VISIBLE = List.of("PENDING_ANALYSIS", "PROCESSING", "FAILED");

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private ApiClient admin;
    private UUID adminId;
    private RecipeTestSupport.User cook;
    private String cookName;

    @BeforeEach
    void signIn() {
        admin = AdminTestSupport.newAdmin(port, jdbc, passwordEncoder, "Watcher");
        adminId = AdminTestSupport.accountId(jdbc, admin);
        cook = RecipeTestSupport.newUser(port, jdbc, "Listed");
        cookName = jdbc.queryForObject("SELECT username FROM user_account WHERE id = ?", String.class, cook.id());
    }

    @AfterEach
    void removeTheRows() {
        jdbc.update("DELETE FROM user_account WHERE id = ?", cook.id());
        admin.close();
        cook.close();
    }

    /** A submission in {@code status}, last changed {@code seconds} after {@link #FUTURE}. */
    private UUID submission(String status, int seconds, String text) {
        UUID id = UUID.randomUUID();
        Timestamp changed = Timestamp.from(FUTURE.plusSeconds(seconds));
        jdbc.update("""
                INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                        status_changed_at, next_attempt_trigger, attempt_count, lease_expires_at,
                                        last_failed_at, last_failure_category)
                VALUES (?, ?, ?, gen_random_uuid(), ?, ?, ?, 'SUBMISSION', 2,
                        CASE WHEN ? = 'PROCESSING' THEN '2100-01-02T00:00:00Z'::timestamptz END,
                        CASE WHEN ? = 'FAILED' THEN now() END,
                        CASE WHEN ? = 'FAILED' THEN 'PROVIDER_ERROR' END)
                """, id, cook.id(), text, status, changed, changed, status, status, status);
        return id;
    }

    private Response list(String query) {
        return admin.get(PATH + "?" + query);
    }

    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        page.path("items")
                .forEach(item -> ids.add(UUID.fromString(item.path("id").asString())));
        return ids;
    }

    @Test
    void eachStatusListsItsOwnSubmissionsNewestChangeFirst() {
        for (String status : VISIBLE) {
            UUID older = submission(status, 10, "Older " + status);
            UUID newer = submission(status, 20, "Newer " + status);
            submission("SAVED", 30, "Saved one");

            Response response = list("status=" + status + "&size=2");

            assertThat(response.status()).isEqualTo(200);
            assertThat(response.header("Cache-Control"))
                    .hasValueSatisfying(v -> assertThat(v).contains("no-store"));
            assertThat(ids(response.json())).as(status).containsExactly(newer, older);
            JsonNode item = response.json().path("items").get(0);
            assertThat(item.size()).isEqualTo(7);
            assertThat(item.path("status").asString()).isEqualTo(status);
            assertThat(item.path("ownerUsername").asString()).isEqualTo(cookName);
            assertThat(item.path("submittedAt").asString()).isEqualTo("2100-01-01T00:00:20Z");
            assertThat(item.path("statusChangedAt").asString()).isEqualTo("2100-01-01T00:00:20Z");
            assertThat(item.path("attemptCount").asInt()).isEqualTo(2);
            assertThat(item.path("title").asString()).isEqualTo("Newer " + status);
        }
    }

    @Test
    void anEntryIsListedByItsTitle() {
        UUID id = submission("FAILED", 60, "The method");
        jdbc.update("UPDATE submission SET title = 'My dal', ingredients_text = 'dal' WHERE id = ?", id);

        JsonNode item = list("status=FAILED&size=1").json().path("items").get(0);

        assertThat(item.path("title").asString()).isEqualTo("My dal");
    }

    @Test
    void aLongTextIsCutAt120CharactersWithAnEllipsis() {
        submission("FAILED", 50, "x".repeat(121));
        submission("FAILED", 40, "y".repeat(120));

        JsonNode items = list("status=FAILED&size=2").json().path("items");

        assertThat(items.get(0).path("title").asString()).isEqualTo("x".repeat(120) + "…");
        assertThat(items.get(1).path("title").asString()).isEqualTo("y".repeat(120));
    }

    private void assertFieldError(String query, String field, String code) {
        Response response = list(query);

        assertThat(response.status()).as(query).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_FAILED");
        JsonNode error = response.json().path("errors").get(0);
        assertThat(error.path("field").asString()).as(query).isEqualTo(field);
        assertThat(error.path("code").asString()).as(query).isEqualTo(code);
    }

    @Test
    void invalidParametersAreRefused() {
        assertFieldError("size=20", "status", "REQUIRED");
        assertFieldError("status=SAVED", "status", "INVALID");
        assertFieldError("status=ANALYSIS_READY", "status", "INVALID");
        assertFieldError("status=DONE", "status", "INVALID");
        assertFieldError("status=FAILED&size=0", "size", "OUT_OF_RANGE");
        assertFieldError("status=FAILED&size=51", "size", "OUT_OF_RANGE");
        assertFieldError("status=FAILED&cursor=nonsense", "cursor", "INVALID");
    }

    @Test
    void pagingReturnsEachRowOnceEvenWhenRowsLeaveTheList() {
        List<UUID> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            rows.add(submission("FAILED", 100 + i, "Row " + i));
        }
        // Two rows changed at the same moment: the ID breaks the tie.
        rows.add(submission("FAILED", 200, "Twin"));
        rows.add(submission("FAILED", 200, "Twin"));

        List<UUID> seen = new ArrayList<>();
        JsonNode page = list("status=FAILED&size=2").json();
        seen.addAll(ids(page));
        // A row already shown is retried between two pages.
        jdbc.update(
                "UPDATE submission SET status = 'PENDING_ANALYSIS', status_changed_at = now() WHERE id = ?",
                seen.get(0));
        while (seen.size() < rows.size()) {
            page = list("status=FAILED&size=2&cursor=" + page.path("nextCursor").asString())
                    .json();
            seen.addAll(ids(page));
        }

        assertThat(seen.subList(0, rows.size())).containsExactlyInAnyOrderElementsOf(rows);
        assertThat(seen.subList(0, rows.size())).doesNotHaveDuplicates();
    }

    @Test
    void theLastPageHasNoCursorAndListingIsNotAudited() {
        submission("PENDING_ANALYSIS", 300, "Waiting");
        int before = auditEntries(jdbc, adminId).size();

        JsonNode page = list("status=PENDING_ANALYSIS&size=50").json();
        for (int i = 0; i < 1000 && !page.path("nextCursor").isNull(); i++) {
            page = list("status=PENDING_ANALYSIS&size=50&cursor="
                            + page.path("nextCursor").asString())
                    .json();
        }

        assertThat(page.path("nextCursor").isNull()).isTrue();
        assertThat(auditEntries(jdbc, adminId)).hasSize(before);
    }
}
