package com.nikhilamin.cooknote.account;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * In-memory login throttle (FR-014, research R13). Failures are counted per (lowercase username,
 * client address) and per client address within a window; reaching a limit blocks that key for
 * the block duration. Accounts are never locked, so nobody can lock another user out. Counters
 * are lost on restart, which is acceptable for the single-process MVP.
 */
@Component
public class LoginThrottle {

    private final LoginThrottleProperties properties;
    private final Clock clock;
    private final Map<String, FailureRecord> byUsernameAndClient = new HashMap<>();
    private final Map<String, FailureRecord> byClient = new HashMap<>();

    public LoginThrottle(LoginThrottleProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** Seconds until a login attempt for this username from this client is allowed; 0 if allowed now. */
    public synchronized long secondsUntilAllowed(String username, String client) {
        Instant now = clock.instant();
        return Math.max(
                remainingSeconds(byUsernameAndClient.get(key(username, client)), now),
                remainingSeconds(byClient.get(client), now));
    }

    /** Records a failed attempt (wrong password or unknown username) and prunes stale records. */
    public synchronized void recordFailure(String username, String client) {
        Instant now = clock.instant();
        prune(now);
        byUsernameAndClient
                .computeIfAbsent(key(username, client), k -> new FailureRecord())
                .fail(now, properties.maxFailuresPerUsername());
        byClient.computeIfAbsent(client, k -> new FailureRecord()).fail(now, properties.maxFailuresPerClient());
    }

    /** A successful login clears the record for its (username, client) key. */
    public synchronized void recordSuccess(String username, String client) {
        byUsernameAndClient.remove(key(username, client));
    }

    /** Number of records held, for tests of pruning. */
    synchronized int recordCount() {
        return byUsernameAndClient.size() + byClient.size();
    }

    private static String key(String username, String client) {
        return username.toLowerCase(Locale.ROOT) + "\u0000" + client;
    }

    private static long remainingSeconds(FailureRecord record, Instant now) {
        if (record == null || record.blockedUntil == null || !now.isBefore(record.blockedUntil)) {
            return 0;
        }
        long millis = Duration.between(now, record.blockedUntil).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }

    private void prune(Instant now) {
        byUsernameAndClient.values().removeIf(record -> record.isStale(now));
        byClient.values().removeIf(record -> record.isStale(now));
    }

    /** Failure times within the window, and the end of the current block if any. */
    private final class FailureRecord {
        private final Deque<Instant> failures = new ArrayDeque<>();
        private Instant blockedUntil;

        void fail(Instant now, int limit) {
            dropOutsideWindow(now);
            failures.addLast(now);
            if (failures.size() >= limit) {
                blockedUntil = now.plus(properties.blockDuration());
                failures.clear();
            }
        }

        boolean isStale(Instant now) {
            dropOutsideWindow(now);
            boolean blocked = blockedUntil != null && now.isBefore(blockedUntil);
            return failures.isEmpty() && !blocked;
        }

        private void dropOutsideWindow(Instant now) {
            Instant windowStart = now.minus(properties.failureWindow());
            while (!failures.isEmpty() && !failures.peekFirst().isAfter(windowStart)) {
                failures.removeFirst();
            }
        }
    }
}
