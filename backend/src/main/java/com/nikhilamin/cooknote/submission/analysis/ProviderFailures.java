package com.nikhilamin.cooknote.submission.analysis;

import com.nikhilamin.cooknote.submission.usage.CostCalculator;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Locale;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.FinishReasonCategory;
import org.springframework.http.HttpStatusCode;

/**
 * Turns what any provider threw or reported into CookNote's failure categories, without naming a
 * provider type (013 research R6, R7). Details carry a status, a finish reason or a class name,
 * never text, because an error body can quote the recipe.
 */
final class ProviderFailures {

    private static final Logger log = LoggerFactory.getLogger(ProviderFailures.class);

    /** These mean the key, the model, the address or the request is wrong: the owner has to act. */
    private static final Set<Integer> SETTINGS_PROBLEMS = Set.of(400, 401, 403, 404, 413);

    /**
     * Spring AI's transient and permanent exceptions, which some providers' starters bring. Named, not
     * imported: neither included starter has them.
     */
    private static final String SPRING_AI_RETRY = "org.springframework.ai.retry";

    private ProviderFailures() {}

    /**
     * The failure for an exception, however it was wrapped.
     *
     * @param estimate what the call may have cost, recorded where it may have been billed
     */
    static AnalyzerResult.ProviderFailure of(RuntimeException thrown, Usage estimate) {
        boolean io = false;
        boolean timedOut = false;
        boolean springAi = false;
        for (Throwable cause = thrown; cause != null; cause = cause.getCause()) {
            Integer status = status(cause);
            if (status != null) {
                return refused(status, cause);
            }
            io |= cause instanceof IOException && !unreadable(cause);
            timedOut |= cause instanceof InterruptedIOException;
            springAi |= cause.getClass().getPackageName().equals(SPRING_AI_RETRY);
        }
        if (timedOut) {
            // A request that timed out may still be answered and billed; a refused connection not.
            return failure(FailureCategory.PROVIDER_ERROR, "provider connection failed", estimate);
        }
        if (io && !springAi) {
            return failure(FailureCategory.PROVIDER_ERROR, "provider connection failed", null);
        }
        return failure(
                FailureCategory.PROVIDER_ERROR,
                "analyzer error " + thrown.getClass().getSimpleName(),
                estimate);
    }

    /**
     * The failure a finish reason means, or null when the answer goes to the validator.
     *
     * @param usage what the answer used
     */
    static AnalyzerResult.@Nullable ProviderFailure of(ChatGenerationMetadata metadata, Usage usage) {
        FinishReasonCategory category = metadata.getFinishReasonCategory();
        String raw = String.valueOf(metadata.getFinishReason()).toLowerCase(Locale.ROOT);
        if (category == FinishReasonCategory.FILTERED || raw.equals("refusal") || raw.equals("content_filter")) {
            return failure(FailureCategory.REFUSED, "provider refused", usage);
        }
        if (category == FinishReasonCategory.TRUNCATED) {
            return failure(FailureCategory.MALFORMED_OUTPUT, "output limit reached", usage);
        }
        return null;
    }

    static AnalyzerResult.ProviderFailure failure(FailureCategory category, String detail, @Nullable Usage usage) {
        return new AnalyzerResult.ProviderFailure(category, detail, usage);
    }

    /** Research R7: the texts over three, and the whole output limit. */
    static Usage estimate(AnalysisRequest request, String model, String promptVersion, int maxOutputTokens) {
        int characters = characters(request.title()) + characters(request.ingredients()) + characters(request.method());
        return new Usage(model, promptVersion, CostCalculator.estimatedInputTokens(characters), maxOutputTokens, true);
    }

    private static int characters(@Nullable String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    private static AnalyzerResult.ProviderFailure refused(int status, Throwable cause) {
        if (SETTINGS_PROBLEMS.contains(status)) {
            log.error(
                    "The AI provider refused the request [status={}, error={}]",
                    status,
                    cause.getClass().getSimpleName());
        }
        return failure(
                status == 429 ? FailureCategory.RATE_LIMITED : FailureCategory.PROVIDER_ERROR,
                "provider status " + status,
                null);
    }

    /** Jackson 2 reports an answer it cannot parse as an IOException, though the call got through. */
    private static boolean unreadable(Throwable cause) {
        return cause.getClass().getPackageName().startsWith("com.fasterxml.jackson");
    }

    /** The HTTP status an exception carries, found by the shape of its method (research R6). */
    private static @Nullable Integer status(Throwable failure) {
        // The provider SDKs' exceptions have "int statusCode()", Spring's "getStatusCode()".
        for (String name : new String[] {"statusCode", "getStatusCode"}) {
            try {
                Object value = failure.getClass().getMethod(name).invoke(failure);
                if (value instanceof Integer status) {
                    return status;
                }
                if (value instanceof HttpStatusCode status) {
                    return status.value();
                }
            } catch (ReflectiveOperationException | RuntimeException ex) {
                // No such method, or not callable: there is no status.
            }
        }
        return null;
    }
}
