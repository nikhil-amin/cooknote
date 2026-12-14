package com.nikhilamin.cooknote.submission.analysis;

/** Which model and prompt an analyzer uses; known before any call (012 research R6, R7). */
public record AnalyzerInfo(String model, String promptVersion) {

    /** Whether attempts cost nothing: only the fake analyzer's. */
    public boolean free() {
        return "fake".equals(model);
    }
}
