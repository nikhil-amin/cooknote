package com.nikhilamin.cooknote.submission;

import com.nikhilamin.cooknote.recipe.RecipeDeleted;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Deleting a recipe also deletes the submission it came from, including the original text and its
 * analysis attempts (004 FR-015, research R6, ADR-0011). Synchronous, so it runs in the delete
 * transaction.
 */
@Component
class SourceSubmissionCleanup {

    private final SubmissionRepository submissions;
    private final SubmissionEventLog events;

    SourceSubmissionCleanup(SubmissionRepository submissions, SubmissionEventLog events) {
        this.submissions = submissions;
        this.events = events;
    }

    @EventListener
    void on(RecipeDeleted deleted) {
        if (submissions.deleteOwned(deleted.sourceSubmissionId(), deleted.ownerId()) > 0) {
            events.record(
                    SubmissionEventLog.Event.SOURCE_SUBMISSION_DELETED,
                    deleted.sourceSubmissionId(),
                    deleted.ownerId(),
                    null,
                    null);
        }
    }
}
