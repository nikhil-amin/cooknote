package com.nikhilamin.cooknote.submission.analysis;

import org.jspecify.annotations.Nullable;

/**
 * Input of one analysis (010 contracts/analyzer-contract.md): the user's three texts. Title and
 * ingredients are null only for entries created before feature 010. The attempt number lets a
 * deterministic analyzer behave differently on a retry (ADR-0005 note); real providers ignore it.
 */
public record AnalysisRequest(
        @Nullable String title, @Nullable String ingredients, String method, int attemptNumber) {

    @Override
    public String toString() {
        // Never the texts: requests can end up in log messages (FR-021).
        return "AnalysisRequest[attemptNumber=" + attemptNumber + "]";
    }
}
