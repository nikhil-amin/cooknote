package com.nikhilamin.cooknote.submission.analysis;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deliberate failures of the fake analyzer (FR-011, research R11). A line {@code #fake:<mode>}
 * applies to every attempt; {@code #fake:<mode>-once} to attempt 1 only, so a retry succeeds
 * (journey §7.7). The directive line is removed before normal parsing. Only active when
 * {@code COOKNOTE_FAKE_ANALYZER_FAILURE_SIMULATION} is on; otherwise the line is ordinary text.
 */
public final class FakeFailureSimulation {

    private static final Pattern DIRECTIVE =
            Pattern.compile("(?m)^[ \\t]*#fake:([a-z-]+?)(-once)?[ \\t]*(?:\\r?\\n|\\r|$)");

    /** The simulated outcomes. */
    public enum Mode {
        EMPTY("empty"),
        MALFORMED("malformed"),
        WRONG_FORMAT("wrong-format"),
        MISSING_FIELDS("missing-fields"),
        PARTIAL("partial"),
        RULE_VIOLATION("rule-violation"),
        PROVIDER_ERROR("provider-error"),
        RATE_LIMITED("rate-limited"),
        TIMEOUT("timeout");

        private final String directive;

        Mode(String directive) {
            this.directive = directive;
        }

        public String directive() {
            return directive;
        }

        static Optional<Mode> fromDirective(String value) {
            for (Mode mode : values()) {
                if (mode.directive.equals(value.toLowerCase(Locale.ROOT))) {
                    return Optional.of(mode);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * The text with the first recognised directive line removed, and the mode that applies to this
     * attempt (empty when the directive is {@code -once} and this is a later attempt).
     */
    public record Parsed(String text, Optional<Mode> mode) {}

    private FakeFailureSimulation() {}

    /** Finds a directive; returns the text unchanged and no mode if there is none. */
    public static Parsed parse(String text, int attemptNumber) {
        Matcher matcher = DIRECTIVE.matcher(text);
        while (matcher.find()) {
            Optional<Mode> mode = Mode.fromDirective(matcher.group(1));
            if (mode.isEmpty()) {
                continue;
            }
            boolean once = matcher.group(2) != null;
            String remaining = text.substring(0, matcher.start()) + text.substring(matcher.end());
            return new Parsed(remaining, once && attemptNumber > 1 ? Optional.empty() : mode);
        }
        return new Parsed(text, Optional.empty());
    }

    /** The analyzer result of a simulated mode. {@code TIMEOUT} blocks until interrupted. */
    public static AnalyzerResult outcome(Mode mode) {
        return switch (mode) {
            case EMPTY -> new AnalyzerResult.RawOutput("", null);
            case MALFORMED ->
                new AnalyzerResult.RawOutput("{\"name\": \"Simulated recipe\", \"classification\": \"VE", null);
            case WRONG_FORMAT -> new AnalyzerResult.RawOutput("[\"simulated\", \"array\"]", null);
            case MISSING_FIELDS ->
                new AnalyzerResult.RawOutput(
                        "{\"classification\": \"VEG\", \"ingredients\": [], \"prepMinutes\": null,"
                                + " \"cookMinutes\": null, \"servings\": null}",
                        null);
            case PARTIAL -> new AnalyzerResult.RawOutput("{\"name\": \"Simulated recipe\"}", null);
            case RULE_VIOLATION ->
                new AnalyzerResult.RawOutput(
                        "{\"name\": \"Simulated recipe\", \"classification\": \"VEGAN\","
                                + " \"ingredients\": [], \"steps\": [\"Simulated step.\"], \"prepMinutes\": null,"
                                + " \"cookMinutes\": null, \"servings\": null}",
                        null);
            case PROVIDER_ERROR ->
                new AnalyzerResult.ProviderFailure(FailureCategory.PROVIDER_ERROR, "simulated provider error", null);
            case RATE_LIMITED ->
                new AnalyzerResult.ProviderFailure(FailureCategory.RATE_LIMITED, "simulated rate limit", null);
            case TIMEOUT -> blockUntilInterrupted();
        };
    }

    private static AnalyzerResult blockUntilInterrupted() {
        try {
            while (true) {
                Thread.sleep(60_000);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return new AnalyzerResult.ProviderFailure(FailureCategory.TIMEOUT, "simulated timeout interrupted", null);
        }
    }
}
