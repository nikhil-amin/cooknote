package com.nikhilamin.cooknote.submission.analysis.eval;

import static org.assertj.core.api.Assertions.fail;

import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import com.nikhilamin.cooknote.submission.analysis.AnalysisRequest;
import com.nikhilamin.cooknote.submission.analysis.AnalyzerResult;
import com.nikhilamin.cooknote.submission.analysis.ClaudeAnalyzerConfiguration;
import com.nikhilamin.cooknote.submission.analysis.RecipeAnalyzer;
import com.nikhilamin.cooknote.submission.analysis.Usage;
import com.nikhilamin.cooknote.submission.usage.CostCalculator;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The owner's accuracy evaluation against the live model (012 FR-020, research R13). It sends the
 * examples in {@code ai-eval/} to Anthropic and costs money, so {@code verify} never runs it:
 * {@code ./mvnw -Pai-eval test}, with {@code ANTHROPIC_API_KEY} in the environment.
 */
@Tag("live-ai")
class LiveAccuracyEvaluation {

    private static final BigDecimal INPUT_PRICE = new BigDecimal("0.10");
    private static final BigDecimal OUTPUT_PRICE = new BigDecimal("0.50");

    @Test
    void evaluate() throws IOException {
        String key = System.getenv("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank() || key.equals("change-me")) {
            fail("Set ANTHROPIC_API_KEY in the environment to run the accuracy evaluation. Nothing was sent.");
        }
        String model = System.getenv().getOrDefault("COOKNOTE_AI_MODEL", "claude-haiku-5-5");
        RecipeAnalyzer analyzer = ClaudeAnalyzerConfiguration.create(
                new AiProperties(
                        "claude", key, model, 4096, INPUT_PRICE, OUTPUT_PRICE, new BigDecimal("5.00"), 20, null),
                Duration.ofSeconds(30));

        List<Map<EvaluationChecks.Check, Boolean>> results = new ArrayList<>();
        List<Long> latencies = new ArrayList<>();
        StringBuilder rows = new StringBuilder("| Example | Failed checks | Seconds |\n|---|---|---|\n");
        int inputTokens = 0;
        int outputTokens = 0;
        for (EvaluationChecks.Example example : EvaluationChecks.examples()) {
            long start = System.nanoTime();
            AnalyzerResult result = null;
            String problem = null;
            try {
                result = analyzer.analyze(
                        new AnalysisRequest(example.title(), example.ingredients(), example.method(), 1));
            } catch (RuntimeException ex) {
                problem = ex.getClass().getSimpleName();
            }
            long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            latencies.add(millis);

            String body = "";
            Usage usage = null;
            switch (result) {
                case AnalyzerResult.RawOutput raw -> {
                    body = raw.body() == null ? "" : raw.body();
                    usage = raw.usage();
                }
                case AnalyzerResult.ProviderFailure failure -> {
                    problem = failure.category().name();
                    usage = failure.usage();
                }
                case null -> {}
            }
            if (usage != null) {
                inputTokens += usage.inputTokens();
                outputTokens += usage.outputTokens();
            }
            Map<EvaluationChecks.Check, Boolean> checks = EvaluationChecks.check(example, body);
            results.add(checks);
            String failed = String.join(
                    ", ",
                    checks.entrySet().stream()
                            .filter(e -> !e.getValue())
                            .map(e -> e.getKey().name())
                            .toList());
            rows.append("| %s | %s%s | %.1f |%n"
                    .formatted(
                            example.id(),
                            failed.isEmpty() ? "none" : failed,
                            problem == null ? "" : " (" + problem + ")",
                            millis / 1000.0));
        }

        latencies.sort(null);
        long p95 = latencies.get((int) Math.ceil(latencies.size() * 0.95) - 1);
        StringBuilder report = new StringBuilder("# Accuracy evaluation: " + model + "\n\n");
        report.append("Verdict: **")
                .append(EvaluationChecks.ready(results) ? "ready" : "not ready")
                .append("**\n\n| Check | Passed |\n|---|---|\n");
        for (EvaluationChecks.Check check : EvaluationChecks.Check.values()) {
            long applies = results.stream().filter(r -> r.containsKey(check)).count();
            long passed = results.stream()
                    .filter(r -> Boolean.TRUE.equals(r.get(check)))
                    .count();
            report.append("| %s | %d of %d |%n".formatted(check, passed, applies));
        }
        report.append("\nTokens: %d in, %d out. Estimated cost: US$%s. 95th percentile latency: %.1f s.%n%n"
                .formatted(
                        inputTokens,
                        outputTokens,
                        CostCalculator.cost(inputTokens, outputTokens, INPUT_PRICE, OUTPUT_PRICE)
                                .toPlainString(),
                        p95 / 1000.0));
        report.append(rows);

        Path file = Path.of("target", "ai-eval", "report.md");
        Files.createDirectories(file.getParent());
        Files.writeString(file, report, StandardCharsets.UTF_8);
        System.out.println(report);
    }
}
