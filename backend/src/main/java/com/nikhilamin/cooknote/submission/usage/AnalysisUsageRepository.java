package com.nikhilamin.cooknote.submission.usage;

import com.nikhilamin.cooknote.submission.AttemptTrigger;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerInfo;
import com.nikhilamin.cooknote.submission.analysis.Usage;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL for {@code analysis_usage} (012 data-model.md): one row per attempt that reaches an analyzer,
 * kept when its recipe, entry or account is deleted. Numbers and names only, never text.
 * Transactions are the caller's.
 */
@Repository
public class AnalysisUsageRepository {

    private final JdbcClient jdbc;

    public AnalysisUsageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private record Unfinished(BigDecimal inputPrice, BigDecimal outputPrice, int requestCharacters) {}

    /** The row of an attempt that is about to start, with the prices in force now. */
    public void insertAtClaim(
            UUID userId,
            UUID submissionId,
            int attemptNo,
            AttemptTrigger trigger,
            AnalyzerInfo analyzer,
            BigDecimal inputPricePerMtok,
            BigDecimal outputPricePerMtok,
            Instant now) {
        jdbc.sql("""
                        INSERT INTO analysis_usage (user_id, submission_id, attempt_no, trigger,
                               counts_toward_daily_limit, started_at, model, prompt_version, input_tokens,
                               output_tokens, usage_estimated, input_price_per_mtok, output_price_per_mtok,
                               estimated_cost_usd, provider)
                        VALUES (:user, :submission, :attemptNo, :trigger, :counts, :now, :model, :prompt, 0, 0,
                               false, :inputPrice, :outputPrice, 0, :provider)
                        """)
                .param("user", userId)
                .param("submission", submissionId)
                .param("attemptNo", attemptNo)
                .param("trigger", trigger.name())
                .param("counts", trigger == AttemptTrigger.SUBMISSION || trigger == AttemptTrigger.OWNER_RETRY)
                .param("now", at(now))
                .param("model", analyzer.model())
                .param("prompt", analyzer.promptVersion())
                .param("inputPrice", inputPricePerMtok)
                .param("outputPrice", outputPricePerMtok)
                .param("provider", analyzer.provider())
                .update();
    }

    /** Records what the attempt used, if its row is still unfinished. No usage means no tokens. */
    public void finish(UUID submissionId, int attemptNo, @Nullable Usage usage, Instant now) {
        unfinished(submissionId, attemptNo)
                .ifPresent(row -> write(
                        submissionId,
                        attemptNo,
                        row,
                        usage == null ? 0 : usage.inputTokens(),
                        usage == null ? 0 : usage.outputTokens(),
                        usage != null && usage.estimated(),
                        usage == null ? null : usage.model(),
                        now));
    }

    /**
     * Finishes an unfinished row with the over-estimate of research R6, for an attempt that may have
     * been billed but never answered.
     */
    public void finishEstimated(UUID submissionId, int attemptNo, int maxOutputTokens, Instant now) {
        unfinished(submissionId, attemptNo)
                .ifPresent(row -> write(
                        submissionId,
                        attemptNo,
                        row,
                        CostCalculator.estimatedInputTokens(row.requestCharacters()),
                        maxOutputTokens,
                        true,
                        null,
                        now));
    }

    private Optional<Unfinished> unfinished(UUID submissionId, int attemptNo) {
        return jdbc.sql("""
                        SELECT u.input_price_per_mtok, u.output_price_per_mtok,
                               coalesce(length(s.title), 0) + coalesce(length(s.ingredients_text), 0)
                                   + length(s.method_text) AS characters
                          FROM analysis_usage u
                          JOIN submission s ON s.id = u.submission_id
                         WHERE u.submission_id = :submission AND u.attempt_no = :attemptNo
                           AND u.finished_at IS NULL
                           FOR UPDATE OF u
                        """)
                .param("submission", submissionId)
                .param("attemptNo", attemptNo)
                .query((rs, n) -> new Unfinished(
                        rs.getBigDecimal("input_price_per_mtok"),
                        rs.getBigDecimal("output_price_per_mtok"),
                        rs.getInt("characters")))
                .optional();
    }

    private void write(
            UUID submissionId,
            int attemptNo,
            Unfinished row,
            int inputTokens,
            int outputTokens,
            boolean estimated,
            @Nullable String model,
            Instant now) {
        jdbc.sql("""
                        UPDATE analysis_usage
                           SET input_tokens = :input, output_tokens = :output, usage_estimated = :estimated,
                               estimated_cost_usd = :cost, finished_at = :now,
                               model = coalesce(cast(:model AS varchar), model)
                         WHERE submission_id = :submission AND attempt_no = :attemptNo AND finished_at IS NULL
                        """)
                .param("input", inputTokens)
                .param("output", outputTokens)
                .param("estimated", estimated)
                .param("model", model)
                .param("cost", CostCalculator.cost(inputTokens, outputTokens, row.inputPrice(), row.outputPrice()))
                .param("now", at(now))
                .param("submission", submissionId)
                .param("attemptNo", attemptNo)
                .update();
    }

    /** The estimated spending of the attempts started in the month beginning at {@code monthStart}. */
    public BigDecimal monthSpend(Instant monthStart) {
        return jdbc.sql("""
                        SELECT coalesce(sum(estimated_cost_usd), 0) FROM analysis_usage
                         WHERE started_at >= :start AND started_at < :end
                        """)
                .param("start", at(monthStart))
                .param("end", at(monthStart).plusMonths(1))
                .query(BigDecimal.class)
                .single();
    }

    /** The user's attempts after {@code since} that count toward the daily limit. */
    public int dailyCount(UUID userId, Instant since) {
        return jdbc.sql("""
                        SELECT count(*) FROM analysis_usage
                         WHERE user_id = :user AND counts_toward_daily_limit AND started_at > :since
                        """)
                .param("user", userId)
                .param("since", at(since))
                .query(Integer.class)
                .single();
    }

    /** When the oldest of those attempts started. */
    public Optional<Instant> oldestCounted(UUID userId, Instant since) {
        return jdbc.sql("""
                        SELECT started_at FROM analysis_usage
                         WHERE user_id = :user AND counts_toward_daily_limit AND started_at > :since
                         ORDER BY started_at
                         LIMIT 1
                        """)
                .param("user", userId)
                .param("since", at(since))
                .query((rs, n) ->
                        rs.getObject("started_at", OffsetDateTime.class).toInstant())
                .optional();
    }

    private static OffsetDateTime at(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
