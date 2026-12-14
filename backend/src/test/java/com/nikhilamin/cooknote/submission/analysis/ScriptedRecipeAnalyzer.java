package com.nikhilamin.cooknote.submission.analysis;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/** A stand-in for a paid analyzer: answers with queued results, in order, and counts the calls. */
public class ScriptedRecipeAnalyzer implements RecipeAnalyzer {

    public static final AnalyzerInfo INFO = new AnalyzerInfo("test-model", "test-prompt", "test-provider");

    private final Queue<Function<AnalysisRequest, AnalyzerResult>> answers = new ConcurrentLinkedQueue<>();
    private final AtomicInteger calls = new AtomicInteger();

    public ScriptedRecipeAnalyzer then(Function<AnalysisRequest, AnalyzerResult> answer) {
        answers.add(answer);
        return this;
    }

    public AnalyzerResult failure(FailureCategory category, int inputTokens, int outputTokens) {
        return new AnalyzerResult.ProviderFailure(category, "scripted", usage(inputTokens, outputTokens));
    }

    public AnalyzerResult answer(String body, int inputTokens, int outputTokens) {
        return new AnalyzerResult.RawOutput(body, usage(inputTokens, outputTokens));
    }

    private static Usage usage(int inputTokens, int outputTokens) {
        return new Usage(INFO.model(), INFO.promptVersion(), inputTokens, outputTokens, false);
    }

    public int calls() {
        return calls.get();
    }

    @Override
    public AnalyzerResult analyze(AnalysisRequest request) {
        calls.incrementAndGet();
        Function<AnalysisRequest, AnalyzerResult> next = answers.poll();
        if (next == null) {
            throw new IllegalStateException("no scripted answer left");
        }
        return next.apply(request);
    }

    @Override
    public AnalyzerInfo info() {
        return INFO;
    }
}
