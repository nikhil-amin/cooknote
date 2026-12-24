package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.shared.throttle.ThrottleEvents;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * The login throttle's rules, counted in the database. Every test uses its own usernames and client
 * addresses, so tests don't share counts.
 */
@SpringBootTest
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class LoginThrottleRulesIT {

    private static final LoginThrottleProperties DEFAULTS =
            new LoginThrottleProperties(5, 20, Duration.ofMinutes(15), Duration.ofMinutes(15));

    @Autowired
    private MutableClock clock;

    @Autowired
    private ThrottleEvents events;

    @Autowired
    private JdbcTemplate jdbc;

    /** Its clock runs ahead, so its rows would count as recent for other test classes. */
    @AfterEach
    void clearThrottleCounts() {
        jdbc.update("DELETE FROM throttle_event");
    }

    private LoginThrottle throttle;
    private String ip1;
    private String ip2;

    @BeforeEach
    void setUp() {
        clock.reset();
        throttle = new LoginThrottle(DEFAULTS, clock, events);
        ip1 = "ip1-" + UUID.randomUUID();
        ip2 = "ip2-" + UUID.randomUUID();
    }

    @Test
    void sixthAttemptForTheSameUsernameAndClientIsBlocked() {
        for (int i = 0; i < 5; i++) {
            assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
            throttle.recordFailure("cook_book", ip1);
        }

        long wait = throttle.secondsUntilAllowed("cook_book", ip1);

        assertThat(wait).isPositive().isLessThanOrEqualTo(15 * 60);
    }

    @Test
    void anotherClientForTheSameUsernameIsStillAllowed() {
        failTimes("cook_book", ip1, 5);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip2)).isZero();
    }

    @Test
    void twentyFailuresFromOneClientBlockANewUsername() {
        for (int i = 0; i < 20; i++) {
            throttle.recordFailure("user" + i, ip1);
        }

        assertThat(throttle.secondsUntilAllowed("brand_new", ip1)).isPositive();
        assertThat(throttle.secondsUntilAllowed("brand_new", ip2)).isZero();
    }

    @Test
    void fewerFailuresThanTheLimitDoNotBlock() {
        failTimes("cook_book", ip1, 4);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
    }

    @Test
    void failuresOutsideTheWindowDoNotCount() {
        failTimes("cook_book", ip1, 4);
        clock.advance(Duration.ofMinutes(16));
        throttle.recordFailure("cook_book", ip1);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
    }

    @Test
    void theBlockLiftsAfterFifteenMinutes() {
        failTimes("cook_book", ip1, 5);
        clock.advance(Duration.ofMinutes(14));
        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isPositive();

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
    }

    @Test
    void theCountStartsAgainAfterABlock() {
        failTimes("cook_book", ip1, 5);
        clock.advance(Duration.ofMinutes(15).plusSeconds(1));

        failTimes("cook_book", ip1, 4);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
    }

    @Test
    void successClearsTheUsernameAndClientRecord() {
        failTimes("cook_book", ip1, 4);

        throttle.recordSuccess("cook_book", ip1);
        throttle.recordFailure("cook_book", ip1);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isZero();
    }

    @Test
    void usernameKeyIgnoresCase() {
        failTimes("Cook_Book", ip1, 3);
        failTimes("COOK_BOOK", ip1, 2);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isPositive();
    }

    @Test
    void twoCopiesOfTheAppShareTheCount() {
        LoginThrottle otherCopy = new LoginThrottle(DEFAULTS, clock, events);
        failTimes("cook_book", ip1, 3);
        otherCopy.recordFailure("cook_book", ip1);
        otherCopy.recordFailure("cook_book", ip1);

        assertThat(throttle.secondsUntilAllowed("cook_book", ip1)).isPositive();
    }

    @Test
    void oldEventsAndExpiredBlocksAreRemoved() {
        failTimes("old_user", ip1, 5);
        assertThat(throttle.recordCount("old_user", ip1)).isEqualTo(6);

        clock.advance(Duration.ofMinutes(31));
        throttle.recordFailure("fresh", ip2);

        assertThat(throttle.recordCount("old_user", ip1)).isZero();
        assertThat(throttle.recordCount("fresh", ip2)).isEqualTo(1);
    }

    @Test
    void noUsernameOrAddressIsStoredAsText() {
        throttle.recordFailure("readable_name", ip1);

        assertThat(throttle.recordCount("readable_name", ip1)).isEqualTo(1);
        assertThat(events.count(ThrottleEvents.key("readable_name"))).isZero();
    }

    private void failTimes(String username, String client, int times) {
        for (int i = 0; i < times; i++) {
            throttle.recordFailure(username, client);
        }
    }
}
