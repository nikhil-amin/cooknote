package com.nikhilamin.cooknote.submission.analysis;

/**
 * The contract every analyzer implements. Business
 * logic depends only on this. {@link ChatModelRecipeAnalyzer} is the implementation, over any Spring
 * AI chat model; when none is configured there is no analyzer and entries wait.
 */
public interface RecipeAnalyzer {

    /**
     * Analyses one submission. May block; must stop promptly when the calling thread is
     * interrupted (the worker enforces the analysis timeout by interrupting it). Must not throw
     * for expected provider problems: return a {@link AnalyzerResult.ProviderFailure} instead.
     */
    AnalyzerResult analyze(AnalysisRequest request);

    /** Which model and prompt this analyzer uses; known before any call. */
    AnalyzerInfo info();
}
