package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.shared.config.SchedulingConfig;
import com.nikhilamin.cooknote.submission.SubmissionRepository.Claimed;
import java.util.List;
import java.util.concurrent.Semaphore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Starts background analyses every second (ADR-0007, research R3). It claims only as many
 * submissions as the analysis executor can start now, so unclaimed rows stay
 * {@code PENDING_ANALYSIS}. Does nothing when {@code cooknote.analysis.poller-enabled} is false.
 */
@Component
public class AnalysisPoller {

    private static final Logger log = LoggerFactory.getLogger(AnalysisPoller.class);

    private final AnalysisWorker worker;
    private final ThreadPoolTaskExecutor executor;
    private final boolean enabled;
    private final Semaphore freeThreads = new Semaphore(SchedulingConfig.ANALYSIS_THREADS);

    public AnalysisPoller(
            AnalysisWorker worker,
            @Qualifier("analysisExecutor") ThreadPoolTaskExecutor executor,
            SubmissionProperties properties) {
        this.worker = worker;
        this.executor = executor;
        this.enabled = properties.pollerEnabled();
    }

    @Scheduled(fixedDelay = 1000, initialDelay = 1000)
    public void poll() {
        if (!enabled) {
            return;
        }
        int free = freeThreads.drainPermits();
        if (free == 0) {
            return;
        }
        List<Claimed> claimed;
        try {
            claimed = worker.claim(free);
        } catch (RuntimeException ex) {
            freeThreads.release(free);
            log.warn("Could not claim submissions for analysis; will try again", ex);
            return;
        }
        freeThreads.release(free - claimed.size());
        for (Claimed row : claimed) {
            try {
                executor.execute(() -> {
                    try {
                        worker.processClaimed(row);
                    } finally {
                        freeThreads.release();
                    }
                });
            } catch (TaskRejectedException ex) {
                // Left PROCESSING; recovery picks it up when the lease expires (FR-019).
                freeThreads.release();
                log.warn("Analysis executor refused a claimed submission [submissionId={}]", row.id());
            }
        }
    }
}
