package com.nikhilamin.cooknote.submission.analysis;

/**
 * Input of one analysis (research R5). The attempt number lets a deterministic analyzer behave
 * differently on a retry (ADR-0005 note); real providers ignore it.
 */
public record AnalysisRequest(String originalText, int attemptNumber) {

    @Override
    public String toString() {
        // Never the text: requests can end up in log messages (FR-028).
        return "AnalysisRequest[attemptNumber=" + attemptNumber + "]";
    }
}
