package com.nikhilamin.cooknote.submission.analysis;

import org.jspecify.annotations.Nullable;

/**
 * Input of one analysis: the user's three texts. Title and
 * ingredients are null only for entries created before the three-field entry form (V12). The attempt number lets a
 * deterministic analyzer behave differently on a retry; real providers ignore it.
 */
public record AnalysisRequest(
        @Nullable String title, @Nullable String ingredients, String method, int attemptNumber) {

    @Override
    public String toString() {
        // Never the texts: requests can end up in log messages.
        return "AnalysisRequest[attemptNumber=" + attemptNumber + "]";
    }
}
