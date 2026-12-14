package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.submission.analysis.FailureCategory;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one INFO line per submission lifecycle event to the {@code cooknote.submission} logger
 * (FR-028, research R17). The only inputs are the event, IDs, the attempt number and a failure
 * category, so submission text, drafts and recipe contents cannot be logged through it.
 */
@Component
public class SubmissionEventLog {

    public static final String LOGGER_NAME = "cooknote.submission";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    public enum Event {
        SUBMITTED,
        ENTRY_EDITED,
        ENTRY_DELETED,
        ANALYSIS_STARTED,
        ANALYSIS_BLOCKED_BUDGET,
        ANALYSIS_BLOCKED_DAILY_LIMIT,
        ANALYSIS_SUCCEEDED,
        ANALYSIS_FAILED,
        ANALYSIS_INTERRUPTED,
        STALE_RESULT_DISCARDED,
        RETRY_REQUESTED,
        RETRY_REFUSED,
        ADMIN_RETRY_REQUESTED,
        ADMIN_RETRY_REFUSED,
        RECIPE_CREATED,
        SOURCE_SUBMISSION_DELETED
    }

    public void record(
            Event event,
            UUID submissionId,
            @Nullable UUID userId,
            @Nullable Integer attempt,
            @Nullable FailureCategory category) {
        StringBuilder line = new StringBuilder("event=")
                .append(event)
                .append(" submissionId=")
                .append(submissionId);
        if (userId != null) {
            line.append(" userId=").append(userId);
        }
        if (attempt != null) {
            line.append(" attempt=").append(attempt);
        }
        if (category != null) {
            line.append(" category=").append(category);
        }
        log.info("{}", line);
    }
}
