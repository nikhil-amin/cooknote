package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL for {@code analysis_attempt}, the history of every analysis run (FR-018, data-model.md
 * analysis_attempt.*). Failure details are built from rule names and field paths only (research
 * R7, R17). Transactions are the caller's.
 */
@Repository
public class AnalysisAttemptRepository {

    private final JdbcClient jdbc;

    public AnalysisAttemptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One attempt row. */
    public record AttemptRow(
            UUID submissionId,
            int attemptNo,
            AttemptTrigger trigger,
            @Nullable UUID triggeredBy,
            Instant startedAt,
            @Nullable Instant finishedAt,
            AttemptOutcome outcome,
            @Nullable FailureCategory failureCategory,
            @Nullable String failureDetail) {}

    public void insertInProgress(
            UUID submissionId, int attemptNo, AttemptTrigger trigger, @Nullable UUID triggeredBy, Instant now) {
        jdbc.sql("""
                        INSERT INTO analysis_attempt (submission_id, attempt_no, trigger, triggered_by, started_at, outcome)
                        VALUES (:submission, :attemptNo, :trigger, :triggeredBy, :now, 'IN_PROGRESS')
                        """)
                .param("submission", submissionId)
                .param("attemptNo", attemptNo)
                .param("trigger", trigger.name())
                .param("triggeredBy", triggeredBy, java.sql.Types.OTHER)
                .param("now", SubmissionRepository.at(now))
                .update();
    }

    /** Finishes an attempt that is still in progress. Returns the number of rows changed. */
    public int finish(
            UUID submissionId,
            int attemptNo,
            AttemptOutcome outcome,
            @Nullable FailureCategory category,
            @Nullable String detail,
            Instant now) {
        return jdbc.sql("""
                        UPDATE analysis_attempt
                           SET outcome = :outcome, failure_category = :category, failure_detail = :detail,
                               finished_at = :now
                         WHERE submission_id = :submission AND attempt_no = :attemptNo AND outcome = 'IN_PROGRESS'
                        """)
                .param("outcome", outcome.name())
                .param("category", category == null ? null : category.name(), java.sql.Types.VARCHAR)
                .param("detail", detail, java.sql.Types.VARCHAR)
                .param("now", SubmissionRepository.at(now))
                .param("submission", submissionId)
                .param("attemptNo", attemptNo)
                .update();
    }

    /** Marks an attempt whose lease expired as interrupted (FR-019). */
    public int interrupt(UUID submissionId, int attemptNo, Instant now) {
        return finish(
                submissionId, attemptNo, AttemptOutcome.INTERRUPTED, FailureCategory.INTERRUPTED, "lease expired", now);
    }

    public List<AttemptRow> findAll(UUID submissionId) {
        return jdbc.sql("""
                        SELECT submission_id, attempt_no, trigger, triggered_by, started_at, finished_at, outcome,
                               failure_category, failure_detail
                          FROM analysis_attempt
                         WHERE submission_id = :submission
                         ORDER BY attempt_no
                        """)
                .param("submission", submissionId)
                .query((rs, n) -> {
                    String category = rs.getString("failure_category");
                    return new AttemptRow(
                            rs.getObject("submission_id", UUID.class),
                            rs.getInt("attempt_no"),
                            AttemptTrigger.valueOf(rs.getString("trigger")),
                            rs.getObject("triggered_by", UUID.class),
                            SubmissionRepository.instant(rs, "started_at"),
                            SubmissionRepository.instant(rs, "finished_at"),
                            AttemptOutcome.valueOf(rs.getString("outcome")),
                            category == null ? null : FailureCategory.valueOf(category),
                            rs.getString("failure_detail"));
                })
                .list();
    }
}
