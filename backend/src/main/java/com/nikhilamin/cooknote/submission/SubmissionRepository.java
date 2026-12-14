package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL for the submission job table (ADR-0007, research R2, R4, R8). Every statement that changes
 * the status is conditional on the current status (and, for completions, on the attempt number,
 * the fencing token) and returns the number of rows it changed. Every owner-facing statement
 * includes {@code owner_id} (research R14); the administrator's statements are limited to
 * unfinished submissions instead (009 research R7). Times come from the caller's {@code Clock}.
 * Transactions are the caller's.
 */
@Repository
public class SubmissionRepository {

    /** Characters of the method shown as the title of an entry without one. */
    public static final int PREVIEW_LENGTH = 120;

    private static final String SELECT_OWNED = """
            SELECT s.id, s.owner_id, s.title, s.ingredients_text, s.method_text, s.status, s.version,
                   s.planned_recipe_id, s.created_at, s.status_changed_at, s.attempt_count, s.retry_count,
                   s.recovery_count, s.lease_expires_at, s.last_failed_at, s.last_failure_category,
                   r.id AS recipe_id
              FROM submission s
              LEFT JOIN recipe r ON r.source_submission_id = s.id
             WHERE s.id = :id AND s.owner_id = :owner
            """;

    private final JdbcClient jdbc;

    public SubmissionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A new submission waiting for its first analysis, triggered by its owner. */
    public void insert(UUID id, UUID ownerId, EntryTexts texts, UUID plannedRecipeId, Instant now) {
        jdbc.sql("""
                        INSERT INTO submission (id, owner_id, title, ingredients_text, method_text, status,
                                                planned_recipe_id, created_at, status_changed_at,
                                                next_attempt_trigger, next_attempt_triggered_by)
                        VALUES (:id, :owner, :title, :ingredients, :method, 'PENDING_ANALYSIS', :recipe, :now, :now,
                                'SUBMISSION', :owner)
                        """)
                .param("id", id)
                .param("owner", ownerId)
                .param("title", texts.title())
                .param("ingredients", texts.ingredients())
                .param("method", texts.method())
                .param("recipe", plannedRecipeId)
                .param("now", at(now))
                .update();
    }

    public Optional<SubmissionRow> findOwned(UUID id, UUID ownerId) {
        return jdbc.sql(SELECT_OWNED)
                .param("id", id)
                .param("owner", ownerId)
                .query(SubmissionRepository::mapRow)
                .optional();
    }

    // --- Background analysis ----------------------------------------------------------------

    /** A submission claimed for analysis: everything the worker needs, and nothing more. */
    public record Claimed(
            UUID id,
            UUID ownerId,
            @Nullable String title,
            @Nullable String ingredients,
            String method,
            UUID plannedRecipeId,
            int attemptNo,
            AttemptTrigger trigger,
            @Nullable UUID triggeredBy,
            @Nullable FailureCategory blocked) {

        public Claimed(
                UUID id,
                UUID ownerId,
                @Nullable String title,
                @Nullable String ingredients,
                String method,
                UUID plannedRecipeId,
                int attemptNo,
                AttemptTrigger trigger,
                @Nullable UUID triggeredBy) {
            this(id, ownerId, title, ingredients, method, plannedRecipeId, attemptNo, trigger, triggeredBy, null);
        }

        /** This claim, refused by a limit before any call (012 research R8). */
        public Claimed blockedBy(FailureCategory category) {
            return new Claimed(
                    id,
                    ownerId,
                    title,
                    ingredients,
                    method,
                    plannedRecipeId,
                    attemptNo,
                    trigger,
                    triggeredBy,
                    category);
        }

        @Override
        public String toString() {
            return "Claimed[id=" + id + ", attemptNo=" + attemptNo + "]";
        }
    }

    /**
     * Claims up to {@code limit} pending submissions, oldest first: {@code PROCESSING}, next
     * attempt number, lease set. Rows locked by another claimer are skipped (research R4).
     */
    public List<Claimed> claim(int limit, Instant now, Duration lease) {
        if (limit <= 0) {
            return List.of();
        }
        return jdbc.sql("""
                        UPDATE submission s
                           SET status = 'PROCESSING', attempt_count = s.attempt_count + 1,
                               lease_expires_at = :leaseExpires, status_changed_at = :now
                         WHERE s.id IN (SELECT id FROM submission
                                         WHERE status = 'PENDING_ANALYSIS'
                                         ORDER BY created_at
                                         LIMIT :limit
                                         FOR UPDATE SKIP LOCKED)
                        RETURNING s.id, s.owner_id, s.title, s.ingredients_text, s.method_text,
                                  s.planned_recipe_id, s.attempt_count, s.next_attempt_trigger,
                                  s.next_attempt_triggered_by
                        """)
                .param("leaseExpires", at(now.plus(lease)))
                .param("now", at(now))
                .param("limit", limit)
                .query((rs, n) -> new Claimed(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_id", UUID.class),
                        rs.getString("title"),
                        rs.getString("ingredients_text"),
                        rs.getString("method_text"),
                        rs.getObject("planned_recipe_id", UUID.class),
                        rs.getInt("attempt_count"),
                        AttemptTrigger.valueOf(rs.getString("next_attempt_trigger")),
                        rs.getObject("next_attempt_triggered_by", UUID.class)))
                .list();
    }

    /** {@code PROCESSING → SAVED}, only for the current attempt. 0 means a stale result. */
    public int completeSaved(UUID id, int attemptNo, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'SAVED', lease_expires_at = NULL, status_changed_at = :now
                         WHERE id = :id AND status = 'PROCESSING' AND attempt_count = :attemptNo
                        """)
                .param("now", at(now))
                .param("id", id)
                .param("attemptNo", attemptNo)
                .update();
    }

    /**
     * True for the running attempt when an administrator started it: an administrator retry, or a
     * recovery of one, which keeps the administrator in {@code next_attempt_triggered_by} (009
     * FR-016). Owner-started and recovery-of-owner attempts have the owner or nothing there.
     */
    private static final String ADMIN_STARTED = "(next_attempt_trigger = 'ADMIN_RETRY'"
            + " OR (next_attempt_trigger = 'RECOVERY' AND next_attempt_triggered_by IS NOT NULL))";

    /**
     * When the owner's retry cooldown starts after a failure: now, unless an administrator started
     * the failed attempt, whose failure leaves the owner's cooldown as it was (009 FR-016).
     * {@code last_failed_at} is already set then, because only a failed submission can be retried.
     */
    private static final String LAST_FAILED_AT = "CASE WHEN " + ADMIN_STARTED + " THEN last_failed_at ELSE :now END";

    /** {@code PROCESSING → FAILED}, only for the current attempt. 0 means a stale result. */
    public int completeFailed(UUID id, int attemptNo, FailureCategory category, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'FAILED', last_failed_at = %s, last_failure_category = :category,
                               lease_expires_at = NULL, status_changed_at = :now
                         WHERE id = :id AND status = 'PROCESSING' AND attempt_count = :attemptNo
                        """.formatted(LAST_FAILED_AT))
                .param("now", at(now))
                .param("category", category.name())
                .param("id", id)
                .param("attemptNo", attemptNo)
                .update();
    }

    /**
     * {@code PROCESSING → FAILED} for an attempt a limit stopped before any call (012 research R8).
     * A stopped owner retry is given back. The owner's cooldown is not started: an earlier failure
     * keeps its time, and an entry that never failed gets one that is already over.
     */
    public int completeBlocked(
            UUID id,
            int attemptNo,
            FailureCategory category,
            boolean ownerRetry,
            Instant cooldownAlreadyOver,
            Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'FAILED', last_failed_at = COALESCE(last_failed_at, :over),
                               last_failure_category = :category, lease_expires_at = NULL,
                               status_changed_at = :now,
                               retry_count = GREATEST(retry_count - :giveBack, 0)
                         WHERE id = :id AND status = 'PROCESSING' AND attempt_count = :attemptNo
                        """)
                .param("over", at(cooldownAlreadyOver))
                .param("category", category.name())
                .param("now", at(now))
                .param("giveBack", ownerRetry ? 1 : 0)
                .param("id", id)
                .param("attemptNo", attemptNo)
                .update();
    }

    /** A {@code PROCESSING} row whose lease expired, locked for recovery. */
    public record Expired(UUID id, UUID ownerId, int attemptNo, int recoveryCount) {}

    /**
     * Recovers every expired lease that no one else is recovering (research R8): within the
     * limit back to {@code PENDING_ANALYSIS} with trigger {@code RECOVERY}, beyond it
     * {@code FAILED} with {@code INTERRUPTED}. Both clear the lease. A recovery of an
     * administrator's attempt keeps the administrator, so its failure also leaves the owner's
     * cooldown alone (009 FR-016). Must run in a transaction.
     *
     * @return the recovered rows, with {@code recoveryCount} before this recovery
     */
    public List<Expired> recoverExpired(Instant now, int maxRecoveries) {
        List<Expired> expired = jdbc.sql("""
                        SELECT id, owner_id, attempt_count, recovery_count
                          FROM submission
                         WHERE status = 'PROCESSING' AND lease_expires_at < :now
                         ORDER BY lease_expires_at
                           FOR UPDATE SKIP LOCKED
                        """)
                .param("now", at(now))
                .query((rs, n) -> new Expired(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_id", UUID.class),
                        rs.getInt("attempt_count"),
                        rs.getInt("recovery_count")))
                .list();
        for (Expired row : expired) {
            if (row.recoveryCount() < maxRecoveries) {
                jdbc.sql("""
                                UPDATE submission
                                   SET status = 'PENDING_ANALYSIS', recovery_count = recovery_count + 1,
                                       next_attempt_trigger = 'RECOVERY',
                                       next_attempt_triggered_by = CASE WHEN %s THEN next_attempt_triggered_by END,
                                       lease_expires_at = NULL, status_changed_at = :now
                                 WHERE id = :id AND status = 'PROCESSING'
                                """.formatted(ADMIN_STARTED))
                        .param("now", at(now))
                        .param("id", row.id())
                        .update();
            } else {
                jdbc.sql("""
                                UPDATE submission
                                   SET status = 'FAILED', last_failed_at = %s, last_failure_category = 'INTERRUPTED',
                                       lease_expires_at = NULL, status_changed_at = :now
                                 WHERE id = :id AND status = 'PROCESSING'
                                """.formatted(LAST_FAILED_AT))
                        .param("now", at(now))
                        .param("id", row.id())
                        .update();
            }
        }
        return expired;
    }

    // --- Owner actions ----------------------------------------------------------------------

    /**
     * {@code FAILED → PENDING_ANALYSIS} for the owner, only after the cooldown and below the limit
     * (FR-015–FR-017, research R4). 0 means refused; the caller re-reads to say why.
     */
    public int retry(UUID id, UUID ownerId, Instant now, Duration cooldown, int maxRetries) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'PENDING_ANALYSIS', retry_count = retry_count + 1,
                               next_attempt_trigger = 'OWNER_RETRY', next_attempt_triggered_by = :owner,
                               status_changed_at = :now
                         WHERE id = :id AND owner_id = :owner AND status = 'FAILED'
                           AND retry_count < :maxRetries AND last_failed_at <= :cutoff
                        """)
                .param("owner", ownerId)
                .param("now", at(now))
                .param("id", id)
                .param("maxRetries", maxRetries)
                .param("cutoff", at(now.minus(cooldown)))
                .update();
    }

    /**
     * Replaces the texts of an entry that is still at {@code version} and waiting, or failed with
     * retries left (research R2, R7). A failed entry goes back to waiting and uses one owner retry,
     * without the cooldown. The poller's claim skips the locked row, so analysis never sees half an
     * edit. 0 means refused; the caller re-reads to say why.
     */
    public int updateEntry(UUID id, UUID ownerId, EntryTexts texts, int version, int maxRetries, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET title = :title, ingredients_text = :ingredients, method_text = :method,
                               version = version + 1,
                               retry_count = retry_count + CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END,
                               next_attempt_trigger = CASE WHEN status = 'FAILED' THEN 'OWNER_RETRY'
                                                           ELSE next_attempt_trigger END,
                               next_attempt_triggered_by = CASE WHEN status = 'FAILED' THEN CAST(:owner AS uuid)
                                                                ELSE next_attempt_triggered_by END,
                               status_changed_at = CASE WHEN status = 'FAILED' THEN CAST(:now AS timestamptz)
                                                        ELSE status_changed_at END,
                               status = CASE WHEN status = 'FAILED' THEN 'PENDING_ANALYSIS' ELSE status END
                         WHERE id = :id AND owner_id = :owner AND version = :version
                           AND (status = 'PENDING_ANALYSIS' OR (status = 'FAILED' AND retry_count < :maxRetries))
                        """)
                .param("title", texts.title())
                .param("ingredients", texts.ingredients())
                .param("method", texts.method())
                .param("now", at(now))
                .param("id", id)
                .param("owner", ownerId)
                .param("version", version)
                .param("maxRetries", maxRetries)
                .update();
    }

    /** Locks the owner's entry until the transaction ends; empty if unknown or not owned. */
    public Optional<SubmissionStatus> lockOwned(UUID id, UUID ownerId) {
        return jdbc.sql("SELECT status FROM submission WHERE id = :id AND owner_id = :owner FOR UPDATE")
                .param("id", id)
                .param("owner", ownerId)
                .query((rs, n) -> SubmissionStatus.valueOf(rs.getString("status")))
                .optional();
    }

    /** Deletes an unfinished entry of the owner; its attempts cascade (research R8). */
    public int deleteOpen(UUID id, UUID ownerId) {
        return jdbc.sql("""
                        DELETE FROM submission
                         WHERE id = :id AND owner_id = :owner AND status IN ('PENDING_ANALYSIS', 'FAILED')
                        """).param("id", id).param("owner", ownerId).update();
    }

    // --- Administrator actions ----------------------------------------------------------------

    /**
     * {@code FAILED → PENDING_ANALYSIS} for an administrator (009 FR-015, research R5): no owner
     * condition, no cooldown and no limit, and {@code retry_count}, which counts the owner's own
     * retries, is left alone. 0 means refused. The caller locks the row first with
     * {@link #lockForAdmin}, so the status it read is the status this update sees.
     */
    public int adminRetry(UUID id, UUID adminId, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'PENDING_ANALYSIS', next_attempt_trigger = 'ADMIN_RETRY',
                               next_attempt_triggered_by = :admin, status_changed_at = :now
                         WHERE id = :id AND status = 'FAILED'
                        """)
                .param("admin", adminId)
                .param("now", at(now))
                .param("id", id)
                .update();
    }

    /**
     * The status of a submission an administrator may see; empty for a saved one exactly as for an
     * unknown one (009 FR-012). Reads nothing else, so no content is loaded to decide. The row stays
     * locked until the caller's transaction ends, so no analysis or owner retry can change the
     * status in between.
     */
    public Optional<SubmissionStatus> lockForAdmin(UUID id) {
        return jdbc.sql("""
                        SELECT status FROM submission
                         WHERE id = :id AND status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED')
                           FOR UPDATE
                        """)
                .param("id", id)
                .query((rs, n) -> SubmissionStatus.valueOf(rs.getString("status")))
                .optional();
    }

    /**
     * Removes one submission of the owner; its attempts cascade. Used only when the recipe saved
     * from it is deleted (004 research R6). 0 means there was none.
     */
    public int deleteOwned(UUID id, UUID ownerId) {
        return jdbc.sql("DELETE FROM submission WHERE id = :id AND owner_id = :owner")
                .param("id", id)
                .param("owner", ownerId)
                .update();
    }

    /** One entry of the owner's list. */
    public record ListRow(
            UUID id,
            SubmissionStatus status,
            Instant createdAt,
            String title,
            @Nullable UUID photoId,
            int photoWidth,
            int photoHeight) {
        @Override
        public String toString() {
            return "ListRow[id=" + id + ", status=" + status + "]";
        }
    }

    /**
     * The owner's open submissions, newest first, one page plus one row so the caller can tell
     * whether more exist (FR-020, index submission_owner_open_idx).
     */
    public List<ListRow> pageOpen(UUID ownerId, int page, int size) {
        return jdbc.sql("""
                        SELECT s.id, s.status, s.created_at,
                               coalesce(s.title, CASE WHEN char_length(s.method_text) > :preview
                                                      THEN left(s.method_text, :preview) || '…'
                                                      ELSE s.method_text END) AS title,
                               p.id AS photo_id, p.width, p.height
                          FROM submission s
                          LEFT JOIN submission_photo p ON p.submission_id = s.id
                         WHERE s.owner_id = :owner AND s.status <> 'SAVED'
                         ORDER BY s.created_at DESC, s.id DESC
                         LIMIT :limit OFFSET :offset
                        """)
                .param("preview", PREVIEW_LENGTH)
                .param("owner", ownerId)
                .param("limit", size + 1)
                .param("offset", (long) page * size)
                .query((rs, n) -> new ListRow(
                        rs.getObject("id", UUID.class),
                        SubmissionStatus.valueOf(rs.getString("status")),
                        instant(rs, "created_at"),
                        rs.getString("title"),
                        rs.getObject("photo_id", UUID.class),
                        rs.getInt("width"),
                        rs.getInt("height")))
                .list();
    }

    // --- Mapping ------------------------------------------------------------------------------

    private static SubmissionRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        String category = rs.getString("last_failure_category");
        return new SubmissionRow(
                rs.getObject("id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("title"),
                rs.getString("ingredients_text"),
                rs.getString("method_text"),
                SubmissionStatus.valueOf(rs.getString("status")),
                rs.getInt("version"),
                rs.getObject("planned_recipe_id", UUID.class),
                instant(rs, "created_at"),
                instant(rs, "status_changed_at"),
                rs.getInt("attempt_count"),
                rs.getInt("retry_count"),
                rs.getInt("recovery_count"),
                instant(rs, "lease_expires_at"),
                instant(rs, "last_failed_at"),
                category == null ? null : FailureCategory.valueOf(category),
                rs.getObject("recipe_id", UUID.class));
    }

    static @Nullable Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
