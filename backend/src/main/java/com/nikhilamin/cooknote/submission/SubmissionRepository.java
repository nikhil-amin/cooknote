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
 * includes {@code owner_id} (research R14). Times come from the caller's {@code Clock}.
 * Transactions are the caller's.
 */
@Repository
public class SubmissionRepository {

    /** Characters of the original text shown in the list (contracts/submissions-api.md). */
    public static final int PREVIEW_LENGTH = 120;

    private static final String SELECT_OWNED = """
            SELECT s.id, s.owner_id, s.original_text, s.status, s.created_at, s.status_changed_at,
                   s.attempt_count, s.retry_count, s.recovery_count, s.lease_expires_at, s.last_failed_at,
                   s.last_failure_category, s.draft::text AS draft, r.id AS recipe_id
              FROM submission s
              LEFT JOIN recipe r ON r.source_submission_id = s.id
             WHERE s.id = :id AND s.owner_id = :owner
            """;

    private final JdbcClient jdbc;

    public SubmissionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A new submission waiting for its first analysis, triggered by its owner. */
    public void insert(UUID id, UUID ownerId, String originalText, Instant now) {
        jdbc.sql("""
                        INSERT INTO submission (id, owner_id, original_text, status, created_at, status_changed_at,
                                                next_attempt_trigger, next_attempt_triggered_by)
                        VALUES (:id, :owner, :text, 'PENDING_ANALYSIS', :now, :now, 'SUBMISSION', :owner)
                        """)
                .param("id", id)
                .param("owner", ownerId)
                .param("text", originalText)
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
            String originalText,
            int attemptNo,
            AttemptTrigger trigger,
            @Nullable UUID triggeredBy) {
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
                        RETURNING s.id, s.owner_id, s.original_text, s.attempt_count,
                                  s.next_attempt_trigger, s.next_attempt_triggered_by
                        """)
                .param("leaseExpires", at(now.plus(lease)))
                .param("now", at(now))
                .param("limit", limit)
                .query((rs, n) -> new Claimed(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_id", UUID.class),
                        rs.getString("original_text"),
                        rs.getInt("attempt_count"),
                        AttemptTrigger.valueOf(rs.getString("next_attempt_trigger")),
                        rs.getObject("next_attempt_triggered_by", UUID.class)))
                .list();
    }

    /** {@code PROCESSING → ANALYSIS_READY}, only for the current attempt. 0 means a stale result. */
    public int completeReady(UUID id, int attemptNo, String draftJson, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'ANALYSIS_READY', draft = CAST(:draft AS jsonb),
                               lease_expires_at = NULL, status_changed_at = :now
                         WHERE id = :id AND status = 'PROCESSING' AND attempt_count = :attemptNo
                        """)
                .param("draft", draftJson)
                .param("now", at(now))
                .param("id", id)
                .param("attemptNo", attemptNo)
                .update();
    }

    /** {@code PROCESSING → FAILED}, only for the current attempt. 0 means a stale result. */
    public int completeFailed(UUID id, int attemptNo, FailureCategory category, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'FAILED', last_failed_at = :now, last_failure_category = :category,
                               lease_expires_at = NULL, status_changed_at = :now
                         WHERE id = :id AND status = 'PROCESSING' AND attempt_count = :attemptNo
                        """)
                .param("now", at(now))
                .param("category", category.name())
                .param("id", id)
                .param("attemptNo", attemptNo)
                .update();
    }

    /** A {@code PROCESSING} row whose lease expired, locked for recovery. */
    public record Expired(UUID id, UUID ownerId, int attemptNo, int recoveryCount) {}

    /**
     * Recovers every expired lease that no one else is recovering (research R8): within the
     * limit back to {@code PENDING_ANALYSIS} with trigger {@code RECOVERY}, beyond it
     * {@code FAILED} with {@code INTERRUPTED}. Both clear the lease. Must run in a transaction.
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
                                       next_attempt_trigger = 'RECOVERY', next_attempt_triggered_by = NULL,
                                       lease_expires_at = NULL, status_changed_at = :now
                                 WHERE id = :id AND status = 'PROCESSING'
                                """).param("now", at(now)).param("id", row.id()).update();
            } else {
                jdbc.sql("""
                                UPDATE submission
                                   SET status = 'FAILED', last_failed_at = :now, last_failure_category = 'INTERRUPTED',
                                       lease_expires_at = NULL, status_changed_at = :now
                                 WHERE id = :id AND status = 'PROCESSING'
                                """).param("now", at(now)).param("id", row.id()).update();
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

    /** {@code ANALYSIS_READY → SAVED} for the owner (FR-024). 0 means refused. */
    public int markSaved(UUID id, UUID ownerId, Instant now) {
        return jdbc.sql("""
                        UPDATE submission
                           SET status = 'SAVED', status_changed_at = :now
                         WHERE id = :id AND owner_id = :owner AND status = 'ANALYSIS_READY'
                        """)
                .param("now", at(now))
                .param("id", id)
                .param("owner", ownerId)
                .update();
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
    public record ListRow(UUID id, SubmissionStatus status, Instant createdAt, String textPreview) {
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
                        SELECT id, status, created_at,
                               CASE WHEN char_length(original_text) > :preview
                                    THEN left(original_text, :preview) || '…'
                                    ELSE original_text END AS text_preview
                          FROM submission
                         WHERE owner_id = :owner AND status <> 'SAVED'
                         ORDER BY created_at DESC, id DESC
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
                        rs.getString("text_preview")))
                .list();
    }

    // --- Mapping ------------------------------------------------------------------------------

    private static SubmissionRow mapRow(ResultSet rs, int rowNum) throws SQLException {
        String category = rs.getString("last_failure_category");
        return new SubmissionRow(
                rs.getObject("id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("original_text"),
                SubmissionStatus.valueOf(rs.getString("status")),
                instant(rs, "created_at"),
                instant(rs, "status_changed_at"),
                rs.getInt("attempt_count"),
                rs.getInt("retry_count"),
                rs.getInt("recovery_count"),
                instant(rs, "lease_expires_at"),
                instant(rs, "last_failed_at"),
                category == null ? null : FailureCategory.valueOf(category),
                rs.getString("draft"),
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
