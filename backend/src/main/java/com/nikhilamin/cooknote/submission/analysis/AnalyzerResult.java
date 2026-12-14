package com.nikhilamin.cooknote.submission.analysis;

import org.jspecify.annotations.Nullable;

/**
 * What an analyzer returns (012 contracts/analyzer-contract.md). The usage is present whenever the
 * provider answered.
 */
public sealed interface AnalyzerResult {

    /** The provider's raw answer: untrusted text that must pass {@link DraftValidator}. */
    record RawOutput(String body, @Nullable Usage usage) implements AnalyzerResult {
        @Override
        public String toString() {
            return "RawOutput[length=" + (body == null ? 0 : body.length()) + "]";
        }
    }

    /** The provider could not answer, or answered without a usable result. */
    record ProviderFailure(
            FailureCategory category,
            String detail,
            @Nullable Usage usage) implements AnalyzerResult {
        @Override
        public String toString() {
            return "ProviderFailure[category=" + category + "]";
        }
    }
}
