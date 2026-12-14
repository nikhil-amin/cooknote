package com.nikhilamin.cooknote.submission;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** FR-016, FR-017, research R9. */
class RetryPolicyTest {

    private static final Instant FAILED_AT = Instant.parse("2026-12-10T09:00:00Z");
    private final RetryPolicy policy = new RetryPolicy(Duration.ofSeconds(60), 5);

    @Test
    void cooldownCountsFromTheLatestFailureRoundedUp() {
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT)).isEqualTo(60);
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT.plusMillis(500)))
                .isEqualTo(60);
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT.plusSeconds(22)))
                .isEqualTo(38);
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT.plusMillis(59_001)))
                .isEqualTo(1);
    }

    @Test
    void zeroWhenTheCooldownHasPassed() {
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT.plusSeconds(60)))
                .isZero();
        assertThat(policy.secondsUntilAvailable(FAILED_AT, FAILED_AT.plusSeconds(3600)))
                .isZero();
    }

    @Test
    void allowedOnlyWhenCooldownPassedAndBelowTheLimit() {
        assertThat(policy.state(true, 0, FAILED_AT, FAILED_AT.plusSeconds(10), null, null))
                .isEqualTo(new RetryPolicy.State(false, 50L, RetryPolicy.BlockedBy.COOLDOWN, 0, 5));
        assertThat(policy.state(true, 4, FAILED_AT, FAILED_AT.plusSeconds(61), null, null))
                .isEqualTo(new RetryPolicy.State(true, 0L, null, 4, 5));
    }

    @Test
    void limitReachedAtMaxRetriesWithNoWaitTime() {
        assertThat(policy.limitReached(4)).isFalse();
        assertThat(policy.limitReached(5)).isTrue();
        assertThat(policy.state(true, 5, FAILED_AT, FAILED_AT.plusSeconds(3600), null, null))
                .isEqualTo(new RetryPolicy.State(false, null, RetryPolicy.BlockedBy.RETRY_LIMIT, 5, 5));
    }

    @Test
    void theBudgetBlocksFirstThenTheDailyLimitThenTheCooldown() {
        Instant now = FAILED_AT.plusSeconds(10);
        Instant budget = now.plusSeconds(1_000);
        Instant daily = now.plusSeconds(500);

        assertThat(policy.state(true, 5, FAILED_AT, now, budget, daily))
                .isEqualTo(new RetryPolicy.State(false, 1_000L, RetryPolicy.BlockedBy.BUDGET, 5, 5));
        assertThat(policy.state(true, 0, FAILED_AT, now, null, daily))
                .isEqualTo(new RetryPolicy.State(false, 500L, RetryPolicy.BlockedBy.DAILY_LIMIT, 0, 5));
        assertThat(policy.state(true, 0, FAILED_AT, now, null, null))
                .isEqualTo(new RetryPolicy.State(false, 50L, RetryPolicy.BlockedBy.COOLDOWN, 0, 5));
        // Waiting out the cooldown would not help an entry with no retries left.
        assertThat(policy.state(true, 5, FAILED_AT, now, null, null))
                .isEqualTo(new RetryPolicy.State(false, null, RetryPolicy.BlockedBy.RETRY_LIMIT, 5, 5));
    }

    @Test
    void notBeingSetUpBlocksBeforeEverythingElseWithNoWaitTime() {
        Instant now = FAILED_AT.plusSeconds(10);

        assertThat(policy.state(false, 5, FAILED_AT, now, now.plusSeconds(1_000), now.plusSeconds(500)))
                .isEqualTo(new RetryPolicy.State(false, null, RetryPolicy.BlockedBy.NOT_CONFIGURED, 5, 5));
        assertThat(policy.state(false, 0, FAILED_AT, now.plusSeconds(3600), null, null))
                .isEqualTo(new RetryPolicy.State(false, null, RetryPolicy.BlockedBy.NOT_CONFIGURED, 0, 5));
    }
}
