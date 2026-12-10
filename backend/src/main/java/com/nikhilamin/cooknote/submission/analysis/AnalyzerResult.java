package com.nikhilamin.cooknote.submission.analysis;

/** What an analyzer returns (contracts/analyzer-contract.md). */
public sealed interface AnalyzerResult {

    /** The provider's raw answer: untrusted text that must pass {@link DraftValidator}. */
    record RawOutput(String body) implements AnalyzerResult {
        @Override
        public String toString() {
            return "RawOutput[length=" + (body == null ? 0 : body.length()) + "]";
        }
    }

    /** The provider could not answer: {@code PROVIDER_ERROR} or {@code RATE_LIMITED}. */
    record ProviderFailure(FailureCategory category, String detail) implements AnalyzerResult {}
}
