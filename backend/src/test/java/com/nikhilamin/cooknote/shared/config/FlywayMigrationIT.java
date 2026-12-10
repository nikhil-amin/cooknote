package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(PostgresTestcontainer.class)
class FlywayMigrationIT {

    private static final String INSERT_ACCOUNT = """
            INSERT INTO user_account (id, username, password_hash, role, created_at)
            VALUES (gen_random_uuid(), ?, '{argon2}not-a-real-hash', ?, now())
            """;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM user_account WHERE username IN ('Cook_Book', 'cook_book', 'Role_Test', 'Schema_Test')");
    }

    @Test
    void schemaIsAtVersion6() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("6");
    }

    @Test
    void historyHasSixSuccessfulMigrations() {
        Integer total = jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class);
        Integer successful =
                jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);

        assertThat(total).isEqualTo(6);
        assertThat(successful).isEqualTo(6);
    }

    @Test
    void createsTheAccountSessionSubmissionAndRecipeTablesOnly() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables)
                .containsExactly(
                        "analysis_attempt",
                        "recipe",
                        "recipe_ingredient",
                        "recipe_step",
                        "spring_session",
                        "spring_session_attributes",
                        "submission",
                        "user_account");
    }

    /** Feature 004: one owner-leading index per sort order of My Recipes (data-model.md V6). */
    @Test
    void recipeListIndexesReplaceTheOwnerIndex() {
        List<String> indexes = jdbcTemplate.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'recipe' AND indexname LIKE 'recipe\\_owner%'
                ORDER BY indexname
                """, String.class);

        assertThat(indexes)
                .containsExactly(
                        "CREATE INDEX recipe_owner_created_idx ON public.recipe USING btree"
                                + " (owner_id, created_at, id)",
                        "CREATE INDEX recipe_owner_name_idx ON public.recipe USING btree"
                                + " (owner_id, lower((name)::text), created_at, id)",
                        "CREATE INDEX recipe_owner_updated_idx ON public.recipe USING btree"
                                + " (owner_id, updated_at DESC, id DESC)");
    }

    @Test
    void usernameIndexIsUniqueOnLowercase() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'user_account_username_lower_uq'", String.class);

        assertThat(definition).startsWith("CREATE UNIQUE INDEX").contains("lower((username)::text)");
    }

    @Test
    void usernamesAreUniqueIgnoringCase() {
        jdbcTemplate.update(INSERT_ACCOUNT, "Cook_Book", "USER");

        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "cook_book", "USER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_username_lower_uq");
    }

    @Test
    void usernameFormatIsChecked() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "a b", "USER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_username_format_ck");
    }

    @Test
    void onlyTheUserRoleIsAllowed() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "Role_Test", "ADMIN"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_role_ck");
    }

    // --- Feature 003: submission, analysis_attempt and recipe constraints (data-model.md) -------

    private java.util.UUID schemaUser() {
        jdbcTemplate.update(INSERT_ACCOUNT, "Schema_Test", "USER");
        return jdbcTemplate.queryForObject(
                "SELECT id FROM user_account WHERE username = 'Schema_Test'", java.util.UUID.class);
    }

    private java.util.UUID insertSubmission(java.util.UUID owner, String text) {
        java.util.UUID id = java.util.UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO submission (id, owner_id, original_text, status, created_at, status_changed_at,
                                        next_attempt_trigger)
                VALUES (?, ?, ?, 'PENDING_ANALYSIS', now(), now(), 'SUBMISSION')
                """, id, owner, text);
        return id;
    }

    @Test
    void submissionChecksRejectInvalidRows() {
        java.util.UUID owner = schemaUser();
        java.util.UUID id = insertSubmission(owner, "Chop onions.");

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET status = 'DONE' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_status_ck");
        assertThatThrownBy(() -> insertSubmission(owner, ""))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_text_length_ck");
        assertThatThrownBy(() -> insertSubmission(owner, "x".repeat(10_001)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_text_length_ck");
        assertThat(insertSubmission(owner, "x".repeat(10_000))).isNotNull();
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET status = 'PROCESSING' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_lease_ck");
        assertThatThrownBy(
                        () -> jdbcTemplate.update("UPDATE submission SET status = 'ANALYSIS_READY' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_draft_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET status = 'FAILED' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_failure_ck");
    }

    @Test
    void originalTextAndOwnerCannotBeUpdated() {
        java.util.UUID owner = schemaUser();
        java.util.UUID id = insertSubmission(owner, "Chop onions.");

        assertThatThrownBy(
                        () -> jdbcTemplate.update("UPDATE submission SET original_text = 'changed' WHERE id = ?", id))
                .hasMessageContaining("submission.original_text is immutable");
        assertThatThrownBy(() ->
                        jdbcTemplate.update("UPDATE submission SET owner_id = gen_random_uuid() WHERE id = ?", id))
                .hasMessageContaining("submission.owner_id is immutable");
        assertThat(jdbcTemplate.queryForObject("SELECT original_text FROM submission WHERE id = ?", String.class, id))
                .isEqualTo("Chop onions.");
    }

    @Test
    void attemptAndRecipeChecksRejectInvalidRows() {
        java.util.UUID owner = schemaUser();
        java.util.UUID id = insertSubmission(owner, "Chop onions.");

        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO analysis_attempt (submission_id, attempt_no, trigger, started_at, outcome)
                        VALUES (?, 1, 'SUBMISSION', now(), 'FAILED')
                        """, id)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("""
                        INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, created_at,
                                            updated_at)
                        VALUES (gen_random_uuid(), ?, ?, 'Dal', 'VEGAN', now(), now())
                        """, owner, id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_classification_ck");
    }
}
