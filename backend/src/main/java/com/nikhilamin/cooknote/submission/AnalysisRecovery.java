package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.SubmissionEventLog.Event;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Expired;
import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import com.nikhilamin.cooknote.submission.usage.AnalysisUsageRepository;
import java.time.Clock;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Recovers analyses whose lease expired (FR-019, research R8): every 30 seconds and once when the
 * application is ready. Within {@code maxRecoveries} the submission goes back to
 * {@code PENDING_ANALYSIS}; beyond it, {@code FAILED} with {@code INTERRUPTED}. Rows whose lease
 * has not expired are never touched, so a restart never steals another instance's work. While no
 * analyzer is configured an entry always goes back to waiting and never fails (014 research R3).
 */
@Component
public class AnalysisRecovery {

    private static final Logger log = LoggerFactory.getLogger(AnalysisRecovery.class);

    private final SubmissionRepository submissions;
    private final AnalysisAttemptRepository attempts;
    private final AnalysisUsageRepository usages;
    private final AiProperties ai;
    private final SubmissionProperties properties;
    private final SubmissionEventLog events;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public AnalysisRecovery(
            SubmissionRepository submissions,
            AnalysisAttemptRepository attempts,
            AnalysisUsageRepository usages,
            AiProperties ai,
            SubmissionProperties properties,
            SubmissionEventLog events,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.submissions = submissions;
        this.attempts = attempts;
        this.usages = usages;
        this.ai = ai;
        this.properties = properties;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void scheduled() {
        if (properties.pollerEnabled()) {
            runSafely();
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        runSafely();
    }

    private void runSafely() {
        try {
            runOnce();
        } catch (RuntimeException ex) {
            log.warn("Analysis recovery failed; will try again", ex);
        }
    }

    /** Recovers every expired lease now. Returns the number of submissions recovered. */
    public int runOnce() {
        List<Expired> recovered = transaction.execute(status -> {
            var now = clock.instant();
            int maxRecoveries = ai.configured() ? properties.maxRecoveries() : Integer.MAX_VALUE;
            List<Expired> rows = submissions.recoverExpired(now, maxRecoveries);
            for (Expired row : rows) {
                attempts.interrupt(row.id(), row.attemptNo(), now);
                usages.finishEstimated(row.id(), row.attemptNo(), ai.maxOutputTokens(), now);
            }
            return rows;
        });
        if (recovered == null) {
            return 0;
        }
        for (Expired row : recovered) {
            events.record(
                    Event.ANALYSIS_INTERRUPTED, row.id(), row.ownerId(), row.attemptNo(), FailureCategory.INTERRUPTED);
        }
        return recovered.size();
    }
}
