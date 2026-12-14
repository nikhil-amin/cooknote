package com.nikhilamin.cooknote.submission;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Owner-retry arithmetic (FR-016, FR-017, research R9). The cooldown counts from the latest
 * failure; the limit counts owner retries only. The server enforces both in the conditional
 * update; this class explains them to the user.
 */
public record RetryPolicy(Duration cooldown, int maxRetries) {

    public static RetryPolicy of(SubmissionProperties properties) {
        return new RetryPolicy(properties.retryCooldown(), properties.maxRetries());
    }

    /** Why Retry would be refused, in order of precedence (012 research R18). */
    public enum BlockedBy {
        /** AI analysis is not set up (014 FR-005); nobody knows when it will be. */
        NOT_CONFIGURED,
        BUDGET,
        DAILY_LIMIT,
        COOLDOWN,
        RETRY_LIMIT
    }

    /** What the screen shows for a failed submission. */
    public record State(
            boolean allowed,
            @Nullable Long availableInSeconds,
            @Nullable BlockedBy blockedBy,
            int retriesUsed,
            int maxRetries) {}

    /**
     * @param configured whether an analyzer is set up
     * @param budgetResumesAt when analysis resumes, or null while the budget lasts
     * @param dailyAvailableAt when the user may analyse again, or null while under the daily limit
     */
    public State state(
            boolean configured,
            int retriesUsed,
            @Nullable Instant lastFailedAt,
            Instant now,
            @Nullable Instant budgetResumesAt,
            @Nullable Instant dailyAvailableAt) {
        if (!configured) {
            return blocked(BlockedBy.NOT_CONFIGURED, null, retriesUsed);
        }
        if (budgetResumesAt != null) {
            return blocked(BlockedBy.BUDGET, secondsUntil(budgetResumesAt, now), retriesUsed);
        }
        if (dailyAvailableAt != null) {
            return blocked(BlockedBy.DAILY_LIMIT, secondsUntil(dailyAvailableAt, now), retriesUsed);
        }
        // No countdown for an entry that has no retry left to wait for.
        if (limitReached(retriesUsed)) {
            return blocked(BlockedBy.RETRY_LIMIT, null, retriesUsed);
        }
        long wait = secondsUntilAvailable(lastFailedAt, now);
        return wait == 0
                ? new State(true, 0L, null, retriesUsed, maxRetries)
                : blocked(BlockedBy.COOLDOWN, wait, retriesUsed);
    }

    private State blocked(BlockedBy reason, @Nullable Long seconds, int retriesUsed) {
        return new State(false, seconds, reason, retriesUsed, maxRetries);
    }

    public boolean limitReached(int retriesUsed) {
        return retriesUsed >= maxRetries;
    }

    /** Whole seconds until the cooldown ends, rounded up; 0 when it has ended. */
    public long secondsUntilAvailable(@Nullable Instant lastFailedAt, Instant now) {
        return lastFailedAt == null ? 0 : secondsUntil(lastFailedAt.plus(cooldown), now);
    }

    /** Whole seconds from now until {@code end}, rounded up; 0 when it has passed. */
    public static long secondsUntil(Instant end, Instant now) {
        Duration remaining = Duration.between(now, end);
        if (remaining.isNegative() || remaining.isZero()) {
            return 0;
        }
        long seconds = remaining.toSeconds();
        return remaining.getNano() == 0 ? seconds : seconds + 1;
    }
}
