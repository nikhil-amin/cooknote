package com.nikhilamin.cooknote.account;

import com.nikhilamin.cooknote.shared.throttle.ThrottleEvents;
import com.nikhilamin.cooknote.shared.throttle.ThrottleEvents.Kind;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Login throttle. Failures are counted per (lowercase username, client address) and per client
 * address within a window; reaching a limit blocks that key for the block duration and starts the
 * count again. Accounts are never locked, so nobody can lock another user out. The counts are kept
 * in the database ({@link ThrottleEvents}), so they survive a restart and every copy of the app
 * shares them.
 */
@Component
public class LoginThrottle {

    private static final List<Kind> KINDS = List.of(Kind.LOGIN_FAILURE, Kind.LOGIN_BLOCK);

    private final LoginThrottleProperties properties;
    private final Clock clock;
    private final ThrottleEvents events;

    public LoginThrottle(LoginThrottleProperties properties, Clock clock, ThrottleEvents events) {
        this.properties = properties;
        this.clock = clock;
        this.events = events;
    }

    /** Seconds until a login attempt for this username from this client is allowed; 0 if allowed now. */
    public long secondsUntilAllowed(String username, String client) {
        Instant now = ThrottleEvents.truncate(clock.instant());
        return Math.max(
                remainingSeconds(events.latest(Kind.LOGIN_BLOCK, usernameKey(username, client)), now),
                remainingSeconds(events.latest(Kind.LOGIN_BLOCK, clientKey(client)), now));
    }

    /** Records a failed attempt (wrong password or unknown username) and removes stale events. */
    public void recordFailure(String username, String client) {
        byte[] usernameKey = usernameKey(username, client);
        byte[] clientKey = clientKey(client);
        events.locked(List.of(usernameKey, clientKey), () -> {
            Instant now = ThrottleEvents.truncate(clock.instant());
            events.deleteUpTo(KINDS, now.minus(properties.failureWindow()).minus(properties.blockDuration()));
            fail(usernameKey, now, properties.maxFailuresPerUsername());
            fail(clientKey, now, properties.maxFailuresPerClient());
            return null;
        });
    }

    /** A successful login clears the record for its (username, client) key. */
    public void recordSuccess(String username, String client) {
        byte[] usernameKey = usernameKey(username, client);
        events.locked(List.of(usernameKey), () -> {
            events.delete(usernameKey, KINDS);
            return null;
        });
    }

    /** Removes events too old to matter. The daily task calls it; failures also remove them as they come. */
    public void removeStale() {
        Instant now = ThrottleEvents.truncate(clock.instant());
        events.deleteUpTo(KINDS, now.minus(properties.failureWindow()).minus(properties.blockDuration()));
    }

    /** Stored events for this (username, client) key, for tests of the clean-up. */
    int recordCount(String username, String client) {
        return events.count(usernameKey(username, client));
    }

    /** Counts the failure; at the limit, blocks the key. Failures before the last block don't count. */
    private void fail(byte[] key, Instant now, int limit) {
        events.record(Kind.LOGIN_FAILURE, key, now);
        Instant windowStart = now.minus(properties.failureWindow());
        Instant countFrom = events.latest(Kind.LOGIN_BLOCK, key)
                .filter(blockedAt -> blockedAt.isAfter(windowStart))
                .orElse(windowStart);
        if (events.countAfter(Kind.LOGIN_FAILURE, key, countFrom) >= limit) {
            events.record(Kind.LOGIN_BLOCK, key, now);
        }
    }

    private long remainingSeconds(Optional<Instant> blockedAt, Instant now) {
        if (blockedAt.isEmpty()) {
            return 0;
        }
        Instant blockedUntil = blockedAt.get().plus(properties.blockDuration());
        if (!now.isBefore(blockedUntil)) {
            return 0;
        }
        long millis = Duration.between(now, blockedUntil).toMillis();
        return Math.max(1, (millis + 999) / 1000);
    }

    private static byte[] usernameKey(String username, String client) {
        return ThrottleEvents.key("login-username\u0000" + username.toLowerCase(Locale.ROOT) + "\u0000" + client);
    }

    private static byte[] clientKey(String client) {
        return ThrottleEvents.key("login-client\u0000" + client);
    }
}
