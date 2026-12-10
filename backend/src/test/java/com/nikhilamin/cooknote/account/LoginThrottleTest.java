package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** FR-014, SC-005, research R13. */
class LoginThrottleTest {

    private static final LoginThrottleProperties DEFAULTS =
            new LoginThrottleProperties(5, 20, Duration.ofMinutes(15), Duration.ofMinutes(15));

    private MutableClock clock;
    private LoginThrottle throttle;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        throttle = new LoginThrottle(DEFAULTS, clock);
    }

    @Test
    void sixthAttemptForTheSameUsernameAndClientIsBlocked() {
        for (int i = 0; i < 5; i++) {
            assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isZero();
            throttle.recordFailure("cook_book", "ip1");
        }

        long wait = throttle.secondsUntilAllowed("cook_book", "ip1");

        assertThat(wait).isPositive().isLessThanOrEqualTo(15 * 60);
    }

    @Test
    void anotherClientForTheSameUsernameIsStillAllowed() {
        failTimes("cook_book", "ip1", 5);

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip2")).isZero();
    }

    @Test
    void twentyFailuresFromOneClientBlockANewUsername() {
        for (int i = 0; i < 20; i++) {
            throttle.recordFailure("user" + i, "ip1");
        }

        assertThat(throttle.secondsUntilAllowed("brand_new", "ip1")).isPositive();
        assertThat(throttle.secondsUntilAllowed("brand_new", "ip2")).isZero();
    }

    @Test
    void fewerFailuresThanTheLimitDoNotBlock() {
        failTimes("cook_book", "ip1", 4);

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isZero();
    }

    @Test
    void failuresOutsideTheWindowDoNotCount() {
        failTimes("cook_book", "ip1", 4);
        clock.advance(Duration.ofMinutes(16));
        throttle.recordFailure("cook_book", "ip1");

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isZero();
    }

    @Test
    void theBlockLiftsAfterFifteenMinutes() {
        failTimes("cook_book", "ip1", 5);
        clock.advance(Duration.ofMinutes(14));
        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isPositive();

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isZero();
    }

    @Test
    void successClearsTheUsernameAndClientRecord() {
        failTimes("cook_book", "ip1", 4);

        throttle.recordSuccess("cook_book", "ip1");
        throttle.recordFailure("cook_book", "ip1");

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isZero();
    }

    @Test
    void usernameKeyIgnoresCase() {
        failTimes("Cook_Book", "ip1", 3);
        failTimes("COOK_BOOK", "ip1", 2);

        assertThat(throttle.secondsUntilAllowed("cook_book", "ip1")).isPositive();
    }

    @Test
    void oldRecordsArePruned() {
        failTimes("old_user", "ip1", 2);
        failTimes("other_old", "ip2", 1);
        assertThat(throttle.recordCount()).isEqualTo(4);

        clock.advance(Duration.ofMinutes(16));
        throttle.recordFailure("fresh", "ip3");

        assertThat(throttle.recordCount()).isEqualTo(2);
    }

    @Test
    void expiredBlocksArePruned() {
        failTimes("cook_book", "ip1", 5);

        clock.advance(Duration.ofMinutes(31));
        throttle.recordFailure("fresh", "ip3");

        assertThat(throttle.recordCount()).isEqualTo(2);
    }

    private void failTimes(String username, String client, int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure(username, client);
        }
    }
}
