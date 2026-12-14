package com.nikhilamin.cooknote.submission;

/**
 * Where an entry is in analysis. Allowed moves (enforced by the SQL in {@link SubmissionRepository}):
 * PENDING_ANALYSIS → PROCESSING → SAVED, FAILED or back to PENDING_ANALYSIS; FAILED →
 * PENDING_ANALYSIS (retry). SAVED is final.
 */
public enum SubmissionStatus {
    PENDING_ANALYSIS,
    PROCESSING,
    FAILED,
    SAVED
}
