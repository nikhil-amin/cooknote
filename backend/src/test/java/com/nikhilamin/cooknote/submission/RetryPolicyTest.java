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
        assertThat(policy.state(0, FAILED_AT, FAILED_AT.plusSeconds(10)))
                .isEqualTo(new RetryPolicy.State(false, 50L, 0, 5));
        assertThat(policy.state(4, FAILED_AT, FAILED_AT.plusSeconds(61)))
                .isEqualTo(new RetryPolicy.State(true, 0L, 4, 5));
    }

    @Test
    void limitReachedAtMaxRetriesWithNoWaitTime() {
        assertThat(policy.limitReached(4)).isFalse();
        assertThat(policy.limitReached(5)).isTrue();
        assertThat(policy.state(5, FAILED_AT, FAILED_AT.plusSeconds(3600)))
                .isEqualTo(new RetryPolicy.State(false, null, 5, 5));
    }
}
