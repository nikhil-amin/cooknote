package com.nikhilamin.cooknote.admin;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The sliding minute per administrator (FR-016, research R6). */
class AdminRetryThrottleTest {

    private final MutableClock clock = new MutableClock();
    private final AdminRetryThrottle throttle = new AdminRetryThrottle(new AdminProperties(3), clock);
    private final UUID admin = UUID.randomUUID();

    @Test
    void theRequestAfterTheLimitWaitsUntilTheOldestLeavesTheWindow() {
        assertThat(throttle.tryAcquire(admin)).isZero();
        clock.advance(Duration.ofSeconds(20));
        assertThat(throttle.tryAcquire(admin)).isZero();
        assertThat(throttle.tryAcquire(admin)).isZero();

        // The first request is a little over 20 s old, so it leaves in just under 40 s.
        assertThat(throttle.tryAcquire(admin)).isBetween(39L, 40L);
    }

    @Test
    void requestsLeaveTheWindowAfterAMinute() {
        for (int i = 0; i < 3; i++) {
            throttle.tryAcquire(admin);
        }
        assertThat(throttle.tryAcquire(admin)).isPositive();

        clock.advance(Duration.ofSeconds(61));

        assertThat(throttle.tryAcquire(admin)).isZero();
    }

    @Test
    void administratorsAreCountedSeparately() {
        for (int i = 0; i < 3; i++) {
            throttle.tryAcquire(admin);
        }

        assertThat(throttle.tryAcquire(UUID.randomUUID())).isZero();
    }
}
