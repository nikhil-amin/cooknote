package com.nikhilamin.cooknote.submission.analysis;

/**
 * The contract every analyzer implements (ADR-0005, contracts/analyzer-contract.md). Business
 * logic depends only on this; the MVP's only implementation is {@link FakeRecipeAnalyzer}.
 */
public interface RecipeAnalyzer {

    /**
     * Analyses one submission. May block; must stop promptly when the calling thread is
     * interrupted (the worker enforces the analysis timeout by interrupting it). Must not throw
     * for expected provider problems: return a {@link AnalyzerResult.ProviderFailure} instead.
     */
    AnalyzerResult analyze(AnalysisRequest request);
}
