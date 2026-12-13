package com.nikhilamin.cooknote.account;

import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes one INFO line per security event to the {@code cooknote.security} logger (FR-027,
 * research R15). The only inputs are the event, the outcome and the internal user ID, so a
 * username, password, hash, session ID or CSRF token cannot be logged through it.
 */
@Component
public class SecurityEventLog {

    public static final String LOGGER_NAME = "cooknote.security";

    private static final Logger log = LoggerFactory.getLogger(LOGGER_NAME);

    public enum Event {
        REGISTER,
        LOGIN,
        LOGOUT,
        USERNAME_CHANGE,
        PASSWORD_CHANGE,
        ACCOUNT_DELETE,
        SESSION_ABSOLUTE_TIMEOUT,
        ADMIN_BOOTSTRAP
    }

    public enum Outcome {
        SUCCESS,
        REJECTED,
        FAILURE,
        THROTTLED,
        EXPIRED,
        SKIPPED
    }

    public void record(Event event, Outcome outcome, @Nullable UUID userId) {
        if (userId != null) {
            log.info("event={} outcome={} userId={}", event, outcome, userId);
        } else {
            log.info("event={} outcome={}", event, outcome);
        }
    }
}
