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

    /** What the screen shows for a failed submission. */
    public record State(boolean allowed, @Nullable Long availableInSeconds, int retriesUsed, int maxRetries) {}

    public State state(int retriesUsed, @Nullable Instant lastFailedAt, Instant now) {
        if (limitReached(retriesUsed)) {
            return new State(false, null, retriesUsed, maxRetries);
        }
        long wait = secondsUntilAvailable(lastFailedAt, now);
        return new State(wait == 0, wait, retriesUsed, maxRetries);
    }

    public boolean limitReached(int retriesUsed) {
        return retriesUsed >= maxRetries;
    }

    /** Whole seconds until the cooldown ends, rounded up; 0 when it has ended. */
    public long secondsUntilAvailable(@Nullable Instant lastFailedAt, Instant now) {
        if (lastFailedAt == null) {
            return 0;
        }
        Duration remaining = Duration.between(now, lastFailedAt.plus(cooldown));
        if (remaining.isNegative() || remaining.isZero()) {
            return 0;
        }
        long seconds = remaining.toSeconds();
        return remaining.getNano() == 0 ? seconds : seconds + 1;
    }
}
