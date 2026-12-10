package com.nikhilamin.cooknote.account;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Removes a user's Spring Session rows with plain SQL inside the caller's transaction (research
 * R3), so password change and account deletion remove sessions atomically with the account
 * change (ADR-0011). Attributes go with their session through ON DELETE CASCADE. The session
 * principal name is the account ID (research R2).
 */
@Component
public class AccountSessions {

    private final JdbcClient jdbc;

    public AccountSessions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Deletes every session of the user. Returns the number of sessions removed. */
    public int deleteAll(UUID userId) {
        return jdbc.sql("DELETE FROM spring_session WHERE principal_name = :principal")
                .param("principal", userId.toString())
                .update();
    }

    /** Deletes every session of the user except {@code currentSessionId}. */
    public int deleteAllExcept(UUID userId, String currentSessionId) {
        return jdbc.sql("DELETE FROM spring_session WHERE principal_name = :principal AND session_id <> :current")
                .param("principal", userId.toString())
                .param("current", currentSessionId)
                .update();
    }
}
