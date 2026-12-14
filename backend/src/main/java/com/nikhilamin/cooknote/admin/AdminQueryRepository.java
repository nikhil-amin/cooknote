package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.admin.dto.AdminAttempt;
import com.nikhilamin.cooknote.admin.dto.AdminDashboard;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionDetail;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionState;
import com.nikhilamin.cooknote.admin.dto.AdminSubmissionSummary;
import com.nikhilamin.cooknote.shared.web.KeysetCursor;
import com.nikhilamin.cooknote.submission.AttemptOutcome;
import com.nikhilamin.cooknote.submission.AttemptTrigger;
import com.nikhilamin.cooknote.submission.SubmissionRepository;
import com.nikhilamin.cooknote.submission.SubmissionStatus;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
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
 * Everything an administrator can read (009 research R7, R10). Read-only. Every submission query
 * lists the three unfinished statuses, names its columns and joins no recipe or photo, so saved content cannot leak through a forgotten check (FR-012, FR-014).
 */
@Repository
public class AdminQueryRepository {

    private final JdbcClient jdbc;

    public AdminQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The dashboard figures, read by one statement so they belong to one moment (research R9). */
    public AdminDashboard dashboard(Instant monthStart, BigDecimal monthBudget, boolean aiConfigured) {
        // "fake" only occurs in rows from before feature 014, which were never sent to a model.
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM user_account WHERE role = 'USER') AS users,
                               (SELECT count(*) FROM recipe) AS recipes,
                               (SELECT count(*) FROM submission
                                 WHERE status IN ('PENDING_ANALYSIS', 'PROCESSING')) AS pending,
                               (SELECT count(*) FROM submission WHERE status = 'FAILED') AS failed,
                               month.spend, month.live
                          FROM (SELECT coalesce(sum(estimated_cost_usd), 0) AS spend,
                                       count(*) FILTER (WHERE provider <> 'fake') AS live
                                  FROM analysis_usage
                                 WHERE started_at >= :monthStart AND started_at < :monthEnd) AS month
                        """)
                .param("monthStart", monthStart.atOffset(ZoneOffset.UTC))
                .param("monthEnd", monthStart.atOffset(ZoneOffset.UTC).plusMonths(1))
                .query((rs, n) -> new AdminDashboard(
                        rs.getLong("users"),
                        rs.getLong("recipes"),
                        rs.getLong("pending"),
                        rs.getLong("failed"),
                        new AdminDashboard.Ai(
                                aiConfigured,
                                dollars(rs.getBigDecimal("spend")),
                                dollars(monthBudget),
                                rs.getLong("live"),
                                rs.getBigDecimal("spend").compareTo(monthBudget) >= 0)))
                .single();
    }

    private static String dollars(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * Submissions in one status, newest status change first, starting after {@code cursor}: one
     * page plus one row, so the caller can tell whether more exist (research R8, index
     * submission_status_changed_idx).
     */
    public List<AdminSubmissionSummary> page(SubmissionStatus status, @Nullable KeysetCursor cursor, int size) {
        String after = cursor == null ? "" : " AND (s.status_changed_at, s.id) < (:time, :id)";
        var statement = jdbc.sql("""
                        SELECT s.id, s.status, u.username, s.created_at, s.status_changed_at, s.attempt_count,
                               coalesce(s.title, CASE WHEN char_length(s.method_text) > :preview
                                                      THEN left(s.method_text, :preview) || '…'
                                                      ELSE s.method_text END) AS title
                          FROM submission s
                          JOIN user_account u ON u.id = s.owner_id
                         WHERE s.status = :status
                           AND s.status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED')
                        """ + after + """

                         ORDER BY s.status_changed_at DESC, s.id DESC
                         LIMIT :limit
                        """)
                .param("preview", SubmissionRepository.PREVIEW_LENGTH)
                .param("status", status.name())
                .param("limit", size + 1);
        if (cursor != null) {
            statement = statement
                    .param("time", cursor.time().atOffset(ZoneOffset.UTC))
                    .param("id", cursor.id());
        }
        return statement
                .query((rs, n) -> new AdminSubmissionSummary(
                        rs.getObject("id", UUID.class),
                        SubmissionStatus.valueOf(rs.getString("status")),
                        rs.getString("username"),
                        instant(rs, "created_at"),
                        instant(rs, "status_changed_at"),
                        rs.getInt("attempt_count"),
                        rs.getString("title")))
                .list();
    }

    /** One submission with its attempts; empty if unknown or saved. */
    public Optional<AdminSubmissionDetail> submissionDetail(UUID id) {
        return jdbc.sql("""
                        SELECT s.id, s.status, u.username, s.created_at, s.status_changed_at, s.title,
                               s.ingredients_text, s.method_text
                          FROM submission s
                          JOIN user_account u ON u.id = s.owner_id
                         WHERE s.id = :id
                           AND s.status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED')
                        """)
                .param("id", id)
                .query((rs, n) -> new AdminSubmissionDetail(
                        rs.getObject("id", UUID.class),
                        SubmissionStatus.valueOf(rs.getString("status")),
                        rs.getString("username"),
                        instant(rs, "created_at"),
                        instant(rs, "status_changed_at"),
                        rs.getString("title"),
                        rs.getString("ingredients_text"),
                        rs.getString("method_text"),
                        attempts(id)))
                .optional();
    }

    /** The status of one submission and when it last changed; empty if unknown or saved. */
    public Optional<AdminSubmissionState> submissionState(UUID id) {
        return jdbc.sql("""
                        SELECT s.id, s.status, s.status_changed_at
                          FROM submission s
                         WHERE s.id = :id
                           AND s.status IN ('PENDING_ANALYSIS', 'PROCESSING', 'FAILED')
                        """)
                .param("id", id)
                .query((rs, n) -> new AdminSubmissionState(
                        rs.getObject("id", UUID.class),
                        SubmissionStatus.valueOf(rs.getString("status")),
                        instant(rs, "status_changed_at")))
                .optional();
    }

    private List<AdminAttempt> attempts(UUID submissionId) {
        return jdbc.sql("""
                        SELECT a.attempt_no, a.trigger, u.username, a.started_at, a.finished_at, a.outcome,
                               a.failure_category, a.failure_detail
                          FROM analysis_attempt a
                          LEFT JOIN user_account u ON u.id = a.triggered_by AND a.trigger = 'ADMIN_RETRY'
                         WHERE a.submission_id = :submission
                         ORDER BY a.attempt_no
                        """)
                .param("submission", submissionId)
                .query((rs, n) -> {
                    String category = rs.getString("failure_category");
                    return new AdminAttempt(
                            rs.getInt("attempt_no"),
                            AttemptTrigger.valueOf(rs.getString("trigger")),
                            rs.getString("username"),
                            instant(rs, "started_at"),
                            instant(rs, "finished_at"),
                            AttemptOutcome.valueOf(rs.getString("outcome")),
                            category == null ? null : FailureCategory.valueOf(category),
                            rs.getString("failure_detail"));
                })
                .list();
    }

    private static @Nullable Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
