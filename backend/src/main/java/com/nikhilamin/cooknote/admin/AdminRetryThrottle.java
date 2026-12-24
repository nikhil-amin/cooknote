package com.nikhilamin.cooknote.admin;

import com.nikhilamin.cooknote.shared.throttle.ThrottleEvents;
import com.nikhilamin.cooknote.shared.throttle.ThrottleEvents.Kind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Limits how many analysis retries one administrator may request in any one minute. The requests
 * are counted in the database ({@link ThrottleEvents}), like the login throttle, so every copy of
 * the app shares them. A counted request stays counted even if the retry is then refused.
 */
@Component
public class AdminRetryThrottle {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final AdminProperties properties;
    private final Clock clock;
    private final ThrottleEvents events;

    public AdminRetryThrottle(AdminProperties properties, Clock clock, ThrottleEvents events) {
        this.properties = properties;
        this.clock = clock;
        this.events = events;
    }

    /**
     * Counts this request if it is within the limit and returns 0; otherwise counts nothing and
     * returns the seconds until the next one is allowed.
     */
    public long tryAcquire(UUID adminId) {
        byte[] key = ThrottleEvents.key("admin-retry\u0000" + adminId);
        return events.locked(List.of(key), () -> {
            Instant now = ThrottleEvents.truncate(clock.instant());
            Instant windowStart = now.minus(WINDOW);
            events.deleteUpTo(List.of(Kind.ADMIN_RETRY), windowStart);
            if (events.countAfter(Kind.ADMIN_RETRY, key, windowStart) < properties.retryLimitPerMinute()) {
                events.record(Kind.ADMIN_RETRY, key, now);
                return 0L;
            }
            Instant oldest =
                    events.oldestAfter(Kind.ADMIN_RETRY, key, windowStart).orElse(now);
            long millis = Duration.between(windowStart, oldest).toMillis();
            return Math.max(1, (millis + 999) / 1000);
        });
    }

    /** Removes requests that have left the window. The daily task calls it. */
    public void removeStale() {
        events.deleteUpTo(
                List.of(Kind.ADMIN_RETRY),
                ThrottleEvents.truncate(clock.instant()).minus(WINDOW));
    }
}
