package com.nikhilamin.cooknote.admin;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Limits how many analysis retries one administrator may request in any one minute (FR-016,
 * NFR-SEC-05, research R6). Held in memory, like the login throttle: losing the counts on restart
 * is acceptable for the single-process MVP.
 */
@Component
public class AdminRetryThrottle {

    private static final Duration WINDOW = Duration.ofMinutes(1);

    private final AdminProperties properties;
    private final Clock clock;
    private final Map<UUID, Deque<Instant>> requests = new HashMap<>();

    public AdminRetryThrottle(AdminProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Counts this request if it is within the limit and returns 0; otherwise counts nothing and
     * returns the seconds until the next one is allowed.
     */
    public synchronized long tryAcquire(UUID adminId) {
        Instant now = clock.instant();
        Instant windowStart = now.minus(WINDOW);
        requests.values().forEach(times -> {
            while (!times.isEmpty() && !times.peekFirst().isAfter(windowStart)) {
                times.removeFirst();
            }
        });
        requests.values().removeIf(Deque::isEmpty);

        Deque<Instant> times = requests.computeIfAbsent(adminId, id -> new ArrayDeque<>());
        if (times.size() < properties.retryLimitPerMinute()) {
            times.addLast(now);
            return 0;
        }
        long millis = Duration.between(windowStart, times.peekFirst()).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }
}
