package com.nikhilamin.cooknote.submission.analysis;

/**
 * The contract every analyzer implements (ADR-0005, contracts/analyzer-contract.md). Business
 * logic depends only on this. {@link FakeRecipeAnalyzer} is the default and the only one tests use;
 * {@link ChatModelRecipeAnalyzer} is the live one, over any Spring AI chat model (ADR-0018).
 */
public interface RecipeAnalyzer {

    /**
     * Analyses one submission. May block; must stop promptly when the calling thread is
     * interrupted (the worker enforces the analysis timeout by interrupting it). Must not throw
     * for expected provider problems: return a {@link AnalyzerResult.ProviderFailure} instead.
     */
    AnalyzerResult analyze(AnalysisRequest request);

    /** Which model and prompt this analyzer uses; known before any call (012 research R6, R7). */
    AnalyzerInfo info();
}
