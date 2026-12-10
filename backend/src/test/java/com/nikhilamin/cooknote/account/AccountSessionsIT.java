package com.nikhilamin.cooknote.account;

import static org.assertj.core.api.Assertions.assertThat;

import com.nikhilamin.cooknote.PostgresTestcontainer;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Research R3: session deletes by principal name, inside the caller's transaction. */
@SpringBootTest
@Import(PostgresTestcontainer.class)
class AccountSessionsIT {

    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();

    @Autowired
    private AccountSessions accountSessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate transactions;

    private String currentA;

    @BeforeEach
    void seedSessions() {
        jdbc.update("DELETE FROM spring_session WHERE principal_name IN (?, ?)", USER_A.toString(), USER_B.toString());
        currentA = insertSession(USER_A);
        insertSession(USER_A);
        insertSession(USER_A);
        insertSession(USER_B);
    }

    @Test
    void deleteAllExceptKeepsTheCurrentSessionAndOtherUsers() {
        int removed = accountSessions.deleteAllExcept(USER_A, currentA);

        assertThat(removed).isEqualTo(2);
        assertThat(sessionIdsOf(USER_A)).containsExactly(currentA);
        assertThat(sessionIdsOf(USER_B)).hasSize(1);
    }

    @Test
    void deleteAllRemovesOnlyThatUsersSessions() {
        int removed = accountSessions.deleteAll(USER_A);

        assertThat(removed).isEqualTo(3);
        assertThat(sessionIdsOf(USER_A)).isEmpty();
        assertThat(sessionIdsOf(USER_B)).hasSize(1);
    }

    @Test
    void attributesAreRemovedWithTheirSession() {
        accountSessions.deleteAll(USER_A);

        Integer orphans = jdbc.queryForObject("""
                SELECT count(*) FROM spring_session_attributes a
                WHERE NOT EXISTS (SELECT 1 FROM spring_session s WHERE s.primary_id = a.session_primary_id)
                """, Integer.class);
        assertThat(orphans).isZero();
    }

    @Test
    void deleteAllJoinsTheCallersTransaction() {
        transactions.executeWithoutResult(status -> {
            accountSessions.deleteAll(USER_A);
            assertThat(sessionIdsOf(USER_A)).isEmpty();
            status.setRollbackOnly();
        });

        assertThat(sessionIdsOf(USER_A)).hasSize(3);
    }

    @Test
    void deleteAllExceptJoinsTheCallersTransaction() {
        transactions.executeWithoutResult(status -> {
            accountSessions.deleteAllExcept(USER_A, currentA);
            status.setRollbackOnly();
        });

        assertThat(sessionIdsOf(USER_A)).hasSize(3);
    }

    private String insertSession(UUID principal) {
        String primaryId = UUID.randomUUID().toString();
        String sessionId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        jdbc.update("""
                INSERT INTO spring_session
                  (primary_id, session_id, creation_time, last_access_time, max_inactive_interval, expiry_time, principal_name)
                VALUES (?, ?, ?, ?, 86400, ?, ?)
                """, primaryId, sessionId, now, now, now + 86_400_000L, principal.toString());
        jdbc.update(
                "INSERT INTO spring_session_attributes (session_primary_id, attribute_name, attribute_bytes) VALUES (?, 'x', ?)",
                primaryId,
                new byte[] {1});
        return sessionId;
    }

    private List<String> sessionIdsOf(UUID principal) {
        return jdbc.queryForList(
                "SELECT trim(session_id) FROM spring_session WHERE principal_name = ?",
                String.class,
                principal.toString());
    }
}
