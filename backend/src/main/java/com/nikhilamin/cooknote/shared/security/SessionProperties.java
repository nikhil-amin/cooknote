package com.nikhilamin.cooknote.shared.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Session timeouts (FR-019, OD-04, research R4). {@code idleTimeout} is bound from
 * {@code server.servlet.session.timeout} through application.yaml, so Spring Session and this
 * class always agree on it. Startup fails if the absolute timeout is shorter than the idle one.
 */
@ConfigurationProperties("cooknote.session")
public record SessionProperties(Duration idleTimeout, Duration absoluteTimeout) {

    static final String IDLE_SETTING = "COOKNOTE_SESSION_IDLE_TIMEOUT";
    static final String ABSOLUTE_SETTING = "COOKNOTE_SESSION_ABSOLUTE_TIMEOUT";

    public SessionProperties {
        requirePositive(idleTimeout, IDLE_SETTING);
        requirePositive(absoluteTimeout, ABSOLUTE_SETTING);
        if (absoluteTimeout.compareTo(idleTimeout) < 0) {
            throw new IllegalArgumentException(ABSOLUTE_SETTING + " (" + absoluteTimeout + ") must not be shorter than "
                    + IDLE_SETTING + " (" + idleTimeout + ").");
        }
    }

    private static void requirePositive(Duration value, String setting) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(setting + " must be a positive duration such as 15m, 24h or 14d.");
        }
    }
}
