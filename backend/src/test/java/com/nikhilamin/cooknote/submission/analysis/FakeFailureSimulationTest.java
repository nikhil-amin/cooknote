package com.nikhilamin.cooknote.submission.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.submission.analysis.FakeFailureSimulation.Mode;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** FR-011, research R11. */
class FakeFailureSimulationTest {

    private static final String RECIPE = "Chop two onions. Fry them for 10 minutes.";

    private final FakeRecipeAnalyzer simulating = new FakeRecipeAnalyzer(WordLists.load(), true);
    private final FakeRecipeAnalyzer plain = new FakeRecipeAnalyzer(WordLists.load(), false);

    static Stream<Arguments> modes() {
        return Stream.of(
                Arguments.of("empty", FailureCategory.EMPTY_RESPONSE),
                Arguments.of("malformed", FailureCategory.MALFORMED_OUTPUT),
                Arguments.of("wrong-format", FailureCategory.UNEXPECTED_FORMAT),
                Arguments.of("missing-fields", FailureCategory.SCHEMA_VIOLATION),
                Arguments.of("partial", FailureCategory.SCHEMA_VIOLATION),
                Arguments.of("rule-violation", FailureCategory.RULE_VIOLATION),
                Arguments.of("provider-error", FailureCategory.PROVIDER_ERROR),
                Arguments.of("rate-limited", FailureCategory.RATE_LIMITED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("modes")
    void eachModeProducesItsCategory(String mode, FailureCategory category) {
        AnalyzerResult result = simulating.analyze(request(RECIPE + "\n#fake:" + mode, 1));

        assertThat(categoryOf(result)).isEqualTo(category);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("modes")
    void onceAppliesToTheFirstAttemptOnly(String mode, FailureCategory category) {
        String text = "#fake:" + mode + "-once\n" + RECIPE;

        assertThat(categoryOf(simulating.analyze(request(text, 1)))).isEqualTo(category);
        AnalyzerResult retry = simulating.analyze(request(text, 2));
        assertThat(DraftValidator.validate(((AnalyzerResult.RawOutput) retry).body()))
                .isInstanceOf(DraftValidator.Result.Valid.class);
    }

    @Test
    void directiveLineNeverBecomesAStep() {
        String text = "#fake:provider-error-once\n" + RECIPE;
        Draft draft = draftOf(((AnalyzerResult.RawOutput) simulating.analyze(request(text, 2))).body());

        assertThat(draft.steps()).containsExactly("Chop two onions.", "Fry them for 10 minutes.");
        assertThat(draft.steps()).noneMatch(step -> step.contains("fake"));
    }

    @Test
    void withSimulationOffTheDirectiveIsOrdinaryText() {
        AnalyzerResult result = plain.analyze(request(RECIPE + "\n#fake:provider-error", 1));

        assertThat(result).isInstanceOf(AnalyzerResult.RawOutput.class);
        Draft draft = draftOf(((AnalyzerResult.RawOutput) result).body());
        assertThat(draft.steps()).anyMatch(step -> step.contains("#fake:provider-error"));
    }

    @Test
    void unknownModeIsOrdinaryText() {
        AnalyzerResult result = simulating.analyze(request("#fake:explode\n" + RECIPE, 1));

        assertThat(result).isInstanceOf(AnalyzerResult.RawOutput.class);
    }

    @Test
    void timeoutBlocksUntilInterrupted() throws Exception {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<AnalyzerResult> call =
                    executor.submit(() -> simulating.analyze(request("#fake:timeout\n" + RECIPE, 1)));

            Assertions.assertThrows(TimeoutException.class, () -> call.get(300, TimeUnit.MILLISECONDS));
            call.cancel(true);
            long start = System.nanoTime();
            executor.shutdown();
            assertThat(executor.awaitTermination(2, TimeUnit.SECONDS)).isTrue();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        }
        assertThat(Mode.TIMEOUT.directive()).isEqualTo("timeout");
    }

    private static AnalysisRequest request(String method, int attempt) {
        return new AnalysisRequest(null, null, method, attempt);
    }

    private static Draft draftOf(String body) {
        return ((DraftValidator.Result.Valid) DraftValidator.validate(body)).draft();
    }

    private static FailureCategory categoryOf(AnalyzerResult result) {
        return switch (result) {
            case AnalyzerResult.ProviderFailure failure -> failure.category();
            case AnalyzerResult.RawOutput raw ->
                switch (DraftValidator.validate(raw.body())) {
                    case DraftValidator.Result.Invalid invalid -> invalid.category();
                    case DraftValidator.Result.Valid valid -> null;
                };
        };
    }
}
