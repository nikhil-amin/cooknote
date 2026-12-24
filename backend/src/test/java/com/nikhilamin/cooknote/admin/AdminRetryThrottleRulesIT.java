package com.nikhilamin.cooknote.admin;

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

/** The sliding minute per administrator, counted in the database. */
@SpringBootTest
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class AdminRetryThrottleRulesIT {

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

    private AdminRetryThrottle throttle;
    private UUID admin;

    @BeforeEach
    void setUp() {
        clock.reset();
        throttle = new AdminRetryThrottle(new AdminProperties(3), clock, events);
        admin = UUID.randomUUID();
    }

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

    @Test
    void twoCopiesOfTheAppShareTheCount() {
        AdminRetryThrottle otherCopy = new AdminRetryThrottle(new AdminProperties(3), clock, events);
        throttle.tryAcquire(admin);
        otherCopy.tryAcquire(admin);
        throttle.tryAcquire(admin);

        assertThat(otherCopy.tryAcquire(admin)).isPositive();
    }
}
