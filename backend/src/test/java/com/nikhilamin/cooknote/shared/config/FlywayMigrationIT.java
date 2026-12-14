package com.nikhilamin.cooknote.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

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

    @Autowired
    private JdbcConnectionDetails connection;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update(
                "DELETE FROM user_account WHERE username IN ('Cook_Book', 'cook_book', 'Role_Test', 'Schema_Test')");
    }

    @Test
    void schemaIsAtVersion13() {
        assertThat(flyway.info().current()).isNotNull();
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("14");
    }

    @Test
    void historyHasThirteenSuccessfulMigrations() {
        Integer total = jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history", Integer.class);
        Integer successful =
                jdbcTemplate.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);

        assertThat(total).isEqualTo(14);
        assertThat(successful).isEqualTo(14);
    }

    @Test
    void createsTheAccountSessionSubmissionRecipeBookmarkPhotoAndAuditTablesOnly() {
        List<String> tables = jdbcTemplate.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history'
                ORDER BY table_name
                """, String.class);

        assertThat(tables)
                .containsExactly(
                        "analysis_attempt",
                        "analysis_usage",
                        "audit_entry",
                        "bookmark",
                        "recipe",
                        "recipe_ingredient",
                        "recipe_photo",
                        "recipe_step",
                        "spring_session",
                        "spring_session_attributes",
                        "submission",
                        "submission_photo",
                        "user_account");
    }

    /**
     * Feature 004: one owner-leading index per sort order of My Recipes (data-model.md V6). Feature
     * 007 adds the partial index for a profile's list and count (data-model.md V9).
     */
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
                        "CREATE INDEX recipe_owner_public_published_idx ON public.recipe USING btree"
                                + " (owner_id, published_at DESC, id DESC)"
                                + " WHERE ((visibility)::text = 'PUBLIC'::text)",
                        "CREATE INDEX recipe_owner_updated_idx ON public.recipe USING btree"
                                + " (owner_id, updated_at DESC, id DESC)");
    }

    // --- Feature 005: visibility, published time and Explore indexes (data-model.md V7) ---------

    @Test
    void recipeVisibilityColumnsHaveTheirDefaultAndNullability() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT column_name || ' ' || data_type || ' ' || is_nullable || ' ' || coalesce(column_default, '-')
                  FROM information_schema.columns
                 WHERE table_name = 'recipe' AND column_name IN ('visibility', 'published_at')
                 ORDER BY column_name
                """, String.class);

        assertThat(columns)
                .containsExactly(
                        "published_at timestamp with time zone YES -",
                        "visibility character varying NO 'PRIVATE'::character varying");
    }

    @Test
    void visibilityAndPublishedTimeAreCheckedTogether() {
        java.util.UUID owner = schemaUser();
        java.util.UUID submission = insertSubmission(owner, "Chop onions.");
        java.util.UUID recipe = java.util.UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, created_at, updated_at)
                VALUES (?, ?, ?, 'Dal', 'VEG', now(), now())
                """, recipe, owner, submission);

        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE recipe SET visibility = 'HIDDEN' WHERE id = ?", recipe))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_visibility_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE recipe SET visibility = 'PUBLIC' WHERE id = ?", recipe))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_published_at_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE recipe SET published_at = now() WHERE id = ?", recipe))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_published_at_ck");
        assertThat(jdbcTemplate.update(
                        "UPDATE recipe SET visibility = 'PUBLIC', published_at = now() WHERE id = ?", recipe))
                .isEqualTo(1);
    }

    /** FR-001: a recipe saved before V7 becomes Private. Runs in a database of its own. */
    @Test
    void recipesSavedBeforeVersion7BecomePrivate() {
        String current = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        jdbcTemplate.execute("CREATE DATABASE before_v7");
        try {
            String url = connection.getJdbcUrl().replace("/" + current, "/before_v7");
            var dataSource = new DriverManagerDataSource(url, connection.getUsername(), connection.getPassword());
            Flyway.configure().dataSource(dataSource).target("6").load().migrate();
            var old = new JdbcTemplate(dataSource);
            old.update(INSERT_ACCOUNT, "Early_Cook", "USER");
            old.update("""
                    INSERT INTO submission (id, owner_id, original_text, status, created_at, status_changed_at,
                                            next_attempt_trigger)
                    SELECT gen_random_uuid(), id, 'Chop onions.', 'PENDING_ANALYSIS', now(), now(), 'SUBMISSION'
                      FROM user_account
                    """);
            old.update("""
                    INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, created_at,
                                        updated_at)
                    SELECT gen_random_uuid(), owner_id, id, 'Dal', 'VEG', now(), now() FROM submission
                    """);

            Flyway.configure().dataSource(dataSource).load().migrate();

            assertThat(old.queryForMap("SELECT visibility, published_at FROM recipe"))
                    .containsEntry("visibility", "PRIVATE")
                    .containsEntry("published_at", null);
        } finally {
            jdbcTemplate.execute("DROP DATABASE before_v7 WITH (FORCE)");
        }
    }

    /** 010 research R10: drafts waiting for review become private recipes. A database of its own. */
    @Test
    void version12SavesWaitingDraftsAsPrivateRecipes() {
        String current = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        jdbcTemplate.execute("CREATE DATABASE before_v12");
        try {
            String url = connection.getJdbcUrl().replace("/" + current, "/before_v12");
            var dataSource = new DriverManagerDataSource(url, connection.getUsername(), connection.getPassword());
            Flyway.configure().dataSource(dataSource).target("11").load().migrate();
            var old = new JdbcTemplate(dataSource);
            old.update(INSERT_ACCOUNT, "Waiting_Cook", "USER");
            String ready = """
                    {"name": " Dal ", "classification": "VEG",
                     "ingredients": [{"name": "toor dal", "quantity": "1", "unit": " cup "},
                                     {"name": "salt", "quantity": null, "unit": ""}],
                     "steps": ["Wash.", "Boil."], "prepMinutes": null, "cookMinutes": 20,
                     "servings": "  ", "notes": []}
                    """;
            String empty = """
                    {"name": "Nothing", "classification": "VEG", "ingredients": [], "steps": ["Stir."],
                     "prepMinutes": null, "cookMinutes": null, "servings": null, "notes": []}
                    """;
            for (String[] row : new String[][] {{"ready", ready}, {"empty", empty}, {"saved", ready}}) {
                old.update("""
                        INSERT INTO submission (id, owner_id, original_text, status, created_at,
                                                status_changed_at, next_attempt_trigger, draft)
                        SELECT gen_random_uuid(), id, ?, ?, now(), now(), 'SUBMISSION', CAST(? AS jsonb)
                          FROM user_account
                        """, row[0], row[0].equals("saved") ? "SAVED" : "ANALYSIS_READY", row[1]);
            }
            old.update("""
                    INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, created_at,
                                        updated_at)
                    SELECT gen_random_uuid(), owner_id, id, 'Saved', 'VEG', now(), now()
                      FROM submission WHERE original_text = 'saved'
                    """);

            Flyway.configure().dataSource(dataSource).load().migrate();

            var converted = old.queryForMap("""
                    SELECT s.status, s.title, s.ingredients_text, s.planned_recipe_id = r.id AS reserved,
                           r.id, r.name, r.cook_minutes, r.servings, r.visibility, r.published_at
                      FROM submission s JOIN recipe r ON r.source_submission_id = s.id
                     WHERE s.method_text = 'ready'
                    """);
            assertThat(converted)
                    .containsEntry("status", "SAVED")
                    .containsEntry("title", null)
                    .containsEntry("ingredients_text", null)
                    .containsEntry("reserved", true)
                    .containsEntry("name", "Dal")
                    .containsEntry("cook_minutes", 20)
                    .containsEntry("servings", null)
                    .containsEntry("visibility", "PRIVATE")
                    .containsEntry("published_at", null);
            assertThat(old.queryForList(
                            "SELECT position || '|' || name || '|' || coalesce(quantity, '-') || '|'"
                                    + " || coalesce(unit, '-') FROM recipe_ingredient WHERE recipe_id = ?"
                                    + " ORDER BY position",
                            String.class,
                            converted.get("id")))
                    .containsExactly("0|toor dal|1|cup", "1|salt|-|-");
            assertThat(old.queryForList(
                            "SELECT position || '|' || text FROM recipe_step WHERE recipe_id = ? ORDER BY position",
                            String.class,
                            converted.get("id")))
                    .containsExactly("0|Wash.", "1|Boil.");
            assertThat(old.queryForMap(
                            "SELECT status, last_failure_category FROM submission WHERE method_text = 'empty'"))
                    .containsEntry("status", "FAILED")
                    .containsEntry("last_failure_category", "RULE_VIOLATION");
            assertThat(old.queryForObject(
                            "SELECT s.planned_recipe_id = r.id FROM submission s"
                                    + " JOIN recipe r ON r.source_submission_id = s.id WHERE s.method_text = 'saved'",
                            Boolean.class))
                    .isTrue();
            assertThat(old.queryForObject(
                            "SELECT count(*) FROM information_schema.columns"
                                    + " WHERE table_name = 'submission' AND column_name = 'draft'",
                            Integer.class))
                    .isZero();
        } finally {
            jdbcTemplate.execute("DROP DATABASE before_v12 WITH (FORCE)");
        }
    }

    @Test
    void trigramSearchAndPartialExploreIndexesExist() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_extension WHERE extname = 'pg_trgm'", Integer.class))
                .isEqualTo(1);
        List<String> indexes = jdbcTemplate.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'recipe' AND indexname LIKE 'recipe\\_public%'
                ORDER BY indexname
                """, String.class);

        assertThat(indexes).hasSize(2);
        assertThat(indexes.get(0))
                .startsWith("CREATE INDEX recipe_public_name_trgm_idx ON public.recipe USING gin")
                .contains("lower((name)::text) gin_trgm_ops")
                .contains("WHERE ((visibility)::text = 'PUBLIC'::text)");
        assertThat(indexes.get(1))
                .startsWith("CREATE INDEX recipe_public_published_idx ON public.recipe USING btree"
                        + " (published_at DESC, id DESC)")
                .contains("WHERE ((visibility)::text = 'PUBLIC'::text)");
    }

    // --- Feature 006: bookmarks (data-model.md V8) ----------------------------------------------

    @Test
    void bookmarkHasThreeRequiredColumns() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT column_name || ' ' || data_type || ' ' || is_nullable
                  FROM information_schema.columns
                 WHERE table_name = 'bookmark'
                 ORDER BY ordinal_position
                """, String.class);

        assertThat(columns)
                .containsExactly("user_id uuid NO", "recipe_id uuid NO", "created_at timestamp with time zone NO");
    }

    @Test
    void bookmarkKeysCascadeFromTheUserAndTheRecipe() {
        List<String> constraints = jdbcTemplate.queryForList("""
                SELECT conname || ' ' || pg_get_constraintdef(oid) FROM pg_constraint
                 WHERE conrelid = 'bookmark'::regclass AND contype IN ('p', 'f')
                 ORDER BY conname
                """, String.class);

        assertThat(constraints)
                .containsExactly(
                        "bookmark_pkey PRIMARY KEY (user_id, recipe_id)",
                        "bookmark_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe(id) ON DELETE CASCADE",
                        "bookmark_user_fk FOREIGN KEY (user_id) REFERENCES user_account(id) ON DELETE CASCADE");
    }

    @Test
    void bookmarkIndexesServeTheSavedListAndRecipeRemoval() {
        List<String> indexes = jdbcTemplate.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'bookmark' AND indexname <> 'bookmark_pkey'
                ORDER BY indexname
                """, String.class);

        assertThat(indexes)
                .containsExactly(
                        "CREATE INDEX bookmark_recipe_idx ON public.bookmark USING btree (recipe_id)",
                        "CREATE INDEX bookmark_user_saved_idx ON public.bookmark USING btree"
                                + " (user_id, created_at DESC, recipe_id DESC)");
    }

    // --- Feature 008: recipe photos (data-model.md "Migration V10") ----------------------------------

    @Test
    void recipePhotoHasFiveRequiredColumns() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT column_name || ' ' || data_type || ' ' || is_nullable
                  FROM information_schema.columns
                 WHERE table_name = 'recipe_photo'
                 ORDER BY ordinal_position
                """, String.class);

        assertThat(columns)
                .containsExactly(
                        "recipe_id uuid NO",
                        "id uuid NO",
                        "width integer NO",
                        "height integer NO",
                        "created_at timestamp with time zone NO");
    }

    @Test
    void recipePhotoKeysAndChecks() {
        List<String> constraints = jdbcTemplate.queryForList("""
                SELECT conname || ' ' || pg_get_constraintdef(oid) FROM pg_constraint
                 WHERE conrelid = 'recipe_photo'::regclass
                   AND contype <> 'n'
                 ORDER BY conname
                """, String.class);

        assertThat(constraints)
                .containsExactly(
                        "recipe_photo_height_ck CHECK (((height >= 1) AND (height <= 1600)))",
                        "recipe_photo_id_uq UNIQUE (id)",
                        "recipe_photo_pkey PRIMARY KEY (recipe_id)",
                        "recipe_photo_recipe_fk FOREIGN KEY (recipe_id) REFERENCES recipe(id) ON DELETE CASCADE",
                        "recipe_photo_width_ck CHECK (((width >= 1) AND (width <= 1600)))");
    }

    @Test
    void aRecipeHasAtMostOnePhotoOfAllowedSizeAndLosesItWhenDeleted() {
        java.util.UUID owner = schemaUser();
        java.util.UUID submission = insertSubmission(owner, "Chop onions.");
        java.util.UUID recipe = java.util.UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO recipe (id, owner_id, source_submission_id, name, classification, created_at, updated_at)
                VALUES (?, ?, ?, 'Dal', 'VEG', now(), now())
                """, recipe, owner, submission);
        String insert = "INSERT INTO recipe_photo (recipe_id, id, width, height, created_at)"
                + " VALUES (?, gen_random_uuid(), ?, ?, now())";

        assertThatThrownBy(() -> jdbcTemplate.update(insert, recipe, 0, 100))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_photo_width_ck");
        assertThatThrownBy(() -> jdbcTemplate.update(insert, recipe, 100, 1601))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_photo_height_ck");
        assertThat(jdbcTemplate.update(insert, recipe, 1600, 1)).isEqualTo(1);
        assertThatThrownBy(() -> jdbcTemplate.update(insert, recipe, 100, 100))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("recipe_photo_pkey");

        jdbcTemplate.update("DELETE FROM recipe WHERE id = ?", recipe);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM recipe_photo WHERE recipe_id = ?", Integer.class, recipe))
                .isZero();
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
    void onlyTheUserAndAdminRolesAreAllowed() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_ACCOUNT, "Role_Test", "OWNER"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("user_account_role_ck");
        assertThat(jdbcTemplate.update(INSERT_ACCOUNT, "Role_Test", "ADMIN")).isEqualTo(1);
    }

    // --- Feature 009: admin trigger, list index and audit log (data-model.md) --------------------

    @Test
    void adminRetryIsAnAllowedTrigger() {
        java.util.UUID id = insertSubmission(schemaUser(), "Chop onions.");
        String attempt = """
                INSERT INTO analysis_attempt (submission_id, attempt_no, trigger, started_at, outcome)
                VALUES (?, ?, ?, now(), 'IN_PROGRESS')
                """;

        assertThat(jdbcTemplate.update("UPDATE submission SET next_attempt_trigger = 'ADMIN_RETRY' WHERE id = ?", id))
                .isEqualTo(1);
        assertThat(jdbcTemplate.update(attempt, id, 1, "ADMIN_RETRY")).isEqualTo(1);
        assertThatThrownBy(() ->
                        jdbcTemplate.update("UPDATE submission SET next_attempt_trigger = 'ROBOT' WHERE id = ?", id))
                .hasMessageContaining("submission_next_trigger_ck");
        assertThatThrownBy(() -> jdbcTemplate.update(attempt, id, 2, "ROBOT"))
                .hasMessageContaining("analysis_attempt_trigger_ck");
    }

    @Test
    void theStatusListIndexExists() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'submission_status_changed_idx'", String.class);

        assertThat(definition).contains("(status, status_changed_at DESC, id DESC)");
    }

    private int insertAudit(
            String actorKind,
            java.util.UUID actorId,
            String action,
            String targetType,
            java.util.UUID targetId,
            String outcome,
            String reason) {
        return jdbcTemplate.update("""
                INSERT INTO audit_entry (id, occurred_at, actor_kind, actor_id, action, target_type, target_id,
                                         outcome, reason)
                VALUES (gen_random_uuid(), now(), ?, ?, ?, ?, ?, ?, ?)
                """, actorKind, actorId, action, targetType, targetId, outcome, reason);
    }

    private void assertAuditRefused(
            String constraint,
            String actorKind,
            java.util.UUID actorId,
            String action,
            String targetType,
            java.util.UUID targetId,
            String outcome,
            String reason) {
        assertThatThrownBy(() -> insertAudit(actorKind, actorId, action, targetType, targetId, outcome, reason))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining(constraint);
    }

    @Test
    void auditChecksRejectInvalidRows() {
        java.util.UUID id = java.util.UUID.randomUUID();

        assertAuditRefused("audit_entry_actor", "ROBOT", null, "SIGN_IN", null, null, "SUCCESS", null);
        assertAuditRefused("audit_entry_actor_ck", "ADMIN", null, "SIGN_IN", null, null, "SUCCESS", null);
        assertAuditRefused("audit_entry_actor_ck", "BOOTSTRAP", id, "SIGN_IN", null, null, "SUCCESS", null);
        assertAuditRefused("audit_entry_action_ck", "ADMIN", id, "PROMOTED", null, null, "SUCCESS", null);
        assertAuditRefused("audit_entry_target_type_ck", "ADMIN", id, "SIGN_IN", "RECIPE", id, "SUCCESS", null);
        assertAuditRefused("audit_entry_target_ck", "ADMIN", id, "SIGN_IN", "ACCOUNT", null, "SUCCESS", null);
        assertAuditRefused("audit_entry_outcome_ck", "ADMIN", id, "SIGN_IN", null, null, "MAYBE", null);
        assertAuditRefused("audit_entry_reason_ck", "ADMIN", id, "SIGN_IN", null, null, "REFUSED", null);
        assertAuditRefused("audit_entry_reason_ck", "ADMIN", id, "SIGN_IN", null, null, "SUCCESS", "CODE");
        assertAuditRefused("audit_entry_reason_format_ck", "ADMIN", id, "SIGN_IN", null, null, "REFUSED", "free text");
    }

    @Test
    void theAuditLogIsAppendOnlyAndKeepsNoForeignKeys() {
        java.util.UUID actor = java.util.UUID.randomUUID();
        insertAudit("ADMIN", actor, "SIGN_IN", null, null, "SUCCESS", null);

        assertThatThrownBy(() ->
                        jdbcTemplate.update("UPDATE audit_entry SET action = 'SIGN_OUT' WHERE actor_id = ?", actor))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM audit_entry WHERE actor_id = ?", actor))
                .hasMessageContaining("append-only");
        assertThat(jdbcTemplate.queryForObject("""
                        SELECT count(*) FROM information_schema.table_constraints
                        WHERE table_name = 'audit_entry' AND constraint_type = 'FOREIGN KEY'
                        """, Integer.class)).isZero();
        jdbcTemplate.execute("TRUNCATE audit_entry");
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM audit_entry", Integer.class))
                .isZero();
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
                INSERT INTO submission (id, owner_id, method_text, planned_recipe_id, status, created_at,
                                        status_changed_at, next_attempt_trigger)
                VALUES (?, ?, ?, gen_random_uuid(), 'PENDING_ANALYSIS', now(), now(), 'SUBMISSION')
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
                .hasMessageContaining("submission_method_length_ck");
        assertThatThrownBy(() -> insertSubmission(owner, "x".repeat(10_001)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_method_length_ck");
        assertThat(insertSubmission(owner, "x".repeat(10_000))).isNotNull();
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET status = 'PROCESSING' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_lease_ck");
        assertThatThrownBy(
                        () -> jdbcTemplate.update("UPDATE submission SET status = 'ANALYSIS_READY' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_status_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET title = 'Dal' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_title_ingredients_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE submission SET status = 'FAILED' WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("submission_failure_ck");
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

    // --- Feature 012: analysis usage and the new failure categories (data-model.md V13) -----------

    private static final String INSERT_USAGE = """
            INSERT INTO analysis_usage (user_id, submission_id, attempt_no, trigger, counts_toward_daily_limit,
                                        started_at, model, prompt_version, input_tokens, output_tokens,
                                        usage_estimated, input_price_per_mtok, output_price_per_mtok,
                                        estimated_cost_usd, provider)
            VALUES (?, ?, ?, ?, ?, now(), 'fake', 'fake', ?, ?, false, 0, 0, ?, 'fake')
            """;

    private java.util.UUID insertAttempt(java.util.UUID owner) {
        java.util.UUID id = insertSubmission(owner, "Chop onions.");
        jdbcTemplate.update("""
                INSERT INTO analysis_attempt (submission_id, attempt_no, trigger, started_at, outcome)
                VALUES (?, 1, 'SUBMISSION', now(), 'IN_PROGRESS')
                """, id);
        return id;
    }

    @Test
    void analysisUsageHasItsColumnsAndNullability() {
        List<String> columns = jdbcTemplate.queryForList("""
                SELECT column_name || ' ' || data_type || coalesce('(' || numeric_precision || ','
                           || numeric_scale || ')', '') || coalesce('(' || character_maximum_length || ')', '')
                           || ' ' || is_nullable
                  FROM information_schema.columns
                 WHERE table_name = 'analysis_usage' AND data_type IN ('numeric', 'character varying')
                 ORDER BY ordinal_position
                """, String.class);
        List<String> nullable = jdbcTemplate.queryForList("""
                SELECT column_name FROM information_schema.columns
                 WHERE table_name = 'analysis_usage' AND is_nullable = 'YES'
                 ORDER BY ordinal_position
                """, String.class);

        assertThat(columns)
                .containsExactly(
                        "trigger character varying(20) NO",
                        "model character varying(100) NO",
                        "prompt_version character varying(50) NO",
                        "input_price_per_mtok numeric(10,4) NO",
                        "output_price_per_mtok numeric(10,4) NO",
                        "estimated_cost_usd numeric(12,6) NO",
                        "provider character varying(50) NO");
        assertThat(nullable).containsExactly("user_id", "submission_id", "attempt_no", "finished_at");
    }

    @Test
    void analysisUsageChecksRejectInvalidRows() {
        java.util.UUID owner = schemaUser();
        java.util.UUID id = insertAttempt(owner);

        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_USAGE, owner, id, 1, "ROBOT", false, 0, 0, 0))
                .hasMessageContaining("analysis_usage_");
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_USAGE, owner, id, 1, "SUBMISSION", false, 0, 0, 0))
                .hasMessageContaining("analysis_usage_counted_ck");
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_USAGE, owner, id, 1, "ADMIN_RETRY", true, 0, 0, 0))
                .hasMessageContaining("analysis_usage_counted_ck");
        for (int[] amounts : new int[][] {{-1, 0, 0}, {0, -1, 0}, {0, 0, -1}}) {
            assertThatThrownBy(() -> jdbcTemplate.update(
                            INSERT_USAGE, owner, id, 1, "SUBMISSION", true, amounts[0], amounts[1], amounts[2]))
                    .hasMessageContaining("analysis_usage_amounts_ck");
        }
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT_USAGE, owner, id, null, "SUBMISSION", true, 0, 0, 0))
                .hasMessageContaining("analysis_usage_link_ck");
    }

    @Test
    void usageOutlivesItsSubmissionAndItsAccountWithTheLinksCleared() {
        java.util.UUID owner = schemaUser();
        java.util.UUID first = insertAttempt(owner);
        java.util.UUID second = insertAttempt(owner);
        jdbcTemplate.update(INSERT_USAGE, owner, first, 1, "SUBMISSION", true, 5, 5, 1);
        jdbcTemplate.update(INSERT_USAGE, owner, second, 1, "SUBMISSION", true, 5, 5, 1);
        List<Long> rows = jdbcTemplate.queryForList(
                "SELECT id FROM analysis_usage WHERE user_id = ? ORDER BY id", Long.class, owner);
        String linked = "SELECT (submission_id IS NULL)::text || (attempt_no IS NULL)::text"
                + " || (user_id IS NULL)::text FROM analysis_usage WHERE id = ?";

        jdbcTemplate.update("DELETE FROM submission WHERE id = ?", first);
        assertThat(jdbcTemplate.queryForObject(linked, String.class, rows.get(0)))
                .isEqualTo("truetruefalse");

        jdbcTemplate.update("DELETE FROM user_account WHERE id = ?", owner);
        assertThat(rows)
                .allSatisfy(row -> assertThat(jdbcTemplate.queryForObject(linked, String.class, row))
                        .isEqualTo("truetruetrue"));
    }

    @Test
    void theNewFailureCategoriesAreAccepted() {
        java.util.UUID owner = schemaUser();
        for (String category : List.of("REFUSED", "BUDGET_REACHED", "DAILY_LIMIT_REACHED")) {
            java.util.UUID id = insertAttempt(owner);

            assertThat(jdbcTemplate.update(
                            "UPDATE submission SET status = 'FAILED', last_failed_at = now(),"
                                    + " last_failure_category = ? WHERE id = ?",
                            category,
                            id))
                    .isEqualTo(1);
            assertThat(jdbcTemplate.update(
                            "UPDATE analysis_attempt SET outcome = 'FAILED', finished_at = now(),"
                                    + " failure_category = ? WHERE submission_id = ?",
                            category,
                            id))
                    .isEqualTo(1);
        }
    }

    /** 013 data-model.md: V14 names the provider of the rows feature 012 left. A database of its own. */
    @Test
    void version14NamesTheProviderOfEarlierUsage() {
        String current = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        jdbcTemplate.execute("CREATE DATABASE before_v14");
        try {
            String url = connection.getJdbcUrl().replace("/" + current, "/before_v14");
            var dataSource = new DriverManagerDataSource(url, connection.getUsername(), connection.getPassword());
            Flyway.configure().dataSource(dataSource).target("13").load().migrate();
            var old = new JdbcTemplate(dataSource);
            String insert = """
                    INSERT INTO analysis_usage (trigger, counts_toward_daily_limit, started_at, model,
                                                prompt_version, input_tokens, output_tokens, usage_estimated,
                                                input_price_per_mtok, output_price_per_mtok, estimated_cost_usd)
                    VALUES ('SUBMISSION', true, now(), ?, 'p', 0, 0, false, 0, 0, 0)
                    """;
            old.update(insert, "fake");
            old.update(insert, "claude-haiku-5-5");

            Flyway.configure().dataSource(dataSource).load().migrate();

            assertThat(old.queryForList(
                            "SELECT model || ' ' || provider FROM analysis_usage ORDER BY id", String.class))
                    .containsExactly("fake fake", "claude-haiku-5-5 anthropic");
            for (String wrong : List.of("Open AI", "p".repeat(51), "")) {
                assertThatThrownBy(() -> old.update("UPDATE analysis_usage SET provider = ?", wrong))
                        .isInstanceOf(org.springframework.dao.DataAccessException.class);
            }
            assertThatThrownBy(() -> old.update("UPDATE analysis_usage SET provider = NULL"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        } finally {
            jdbcTemplate.execute("DROP DATABASE before_v14 WITH (FORCE)");
        }
    }

    @Test
    void theUsageIndexesExist() {
        List<String> indexes = jdbcTemplate.queryForList("""
                SELECT indexdef FROM pg_indexes
                WHERE tablename = 'analysis_usage' AND indexname LIKE '%\\_idx'
                ORDER BY indexname
                """, String.class);

        assertThat(indexes)
                .containsExactly(
                        "CREATE INDEX analysis_usage_daily_idx ON public.analysis_usage USING btree"
                                + " (user_id, started_at) WHERE counts_toward_daily_limit",
                        "CREATE INDEX analysis_usage_started_idx ON public.analysis_usage USING btree (started_at)");
    }
}
