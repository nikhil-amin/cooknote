package com.nikhilamin.cooknote.submission;

/** What started an analysis attempt (FR-018, data-model.md analysis_attempt.trigger). */
public enum AttemptTrigger {
    SUBMISSION,
    OWNER_RETRY,
    RECOVERY,
    ADMIN_RETRY
}
