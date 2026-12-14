package com.nikhilamin.cooknote.submission.analysis;

/**
 * Which model and prompt an analyzer uses, and whose it is; known before any call (012 research R6,
 * R7, 013 research R9).
 *
 * @param provider {@code fake} or the Spring AI chat model ID
 */
public record AnalyzerInfo(String model, String promptVersion, String provider) {

    /** Whether attempts cost nothing: only the fake analyzer's. */
    public boolean free() {
        return FakeRecipeAnalyzer.ID.equals(provider);
    }
}
