package com.nikhilamin.cooknote.audit;

import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntries;
import static com.nikhilamin.cooknote.admin.AdminTestSupport.auditEntriesFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nikhilamin.cooknote.MutableTestClock;
import com.nikhilamin.cooknote.MutableTestClock.MutableClock;
import com.nikhilamin.cooknote.PostgresTestcontainer;
import com.nikhilamin.cooknote.account.ApiClient;
import com.nikhilamin.cooknote.admin.AdminTestSupport.AuditRow;
import com.nikhilamin.cooknote.submission.SubmissionTestSupport;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** The audit log in the database (FR-019, FR-020; data-model.md audit_entry). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestcontainer.class, MutableTestClock.class})
class AuditLogIT {

    @LocalServerPort
    private int port;

    @Autowired
    private AuditLog auditLog;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private MutableClock clock;

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }

    @Test
    void aSuccessNeedsTheCallersTransaction() {
        UUID actor = UUID.randomUUID();

        assertThatThrownBy(() -> auditLog.record(AuditActorKind.ADMIN, actor, AuditAction.SIGN_IN, null, null))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(auditEntries(jdbc, actor)).isEmpty();
    }

    @Test
    void aSuccessIsRolledBackWithItsAction() {
        UUID actor = UUID.randomUUID();

        transaction().executeWithoutResult(status -> {
            auditLog.record(AuditActorKind.ADMIN, actor, AuditAction.SIGN_IN, null, null);
            status.setRollbackOnly();
        });

        assertThat(auditEntries(jdbc, actor)).isEmpty();
    }

    @Test
    void aRefusalSurvivesTheCallersRollback() {
        UUID actor = UUID.randomUUID();
        UUID target = UUID.randomUUID();

        transaction().executeWithoutResult(status -> {
            auditLog.recordRefusal(
                    AuditActorKind.ADMIN,
                    actor,
                    AuditAction.RETRY_REQUESTED,
                    AuditTargetType.SUBMISSION,
                    target,
                    "SUBMISSION_NOT_FOUND");
            status.setRollbackOnly();
        });

        assertThat(auditEntries(jdbc, actor))
                .containsExactly(new AuditRow(
                        "ADMIN", actor, "RETRY_REQUESTED", "SUBMISSION", target, "REFUSED", "SUBMISSION_NOT_FOUND"));
    }

    @Test
    void theTimeComesFromTheClock() {
        UUID actor = UUID.randomUUID();
        clock.advance(Duration.ofDays(3));
        Instant before = clock.instant().minusSeconds(1);

        transaction()
                .executeWithoutResult(
                        status -> auditLog.record(AuditActorKind.ADMIN, actor, AuditAction.SIGN_OUT, null, null));

        Timestamp occurredAt =
                jdbc.queryForObject("SELECT occurred_at FROM audit_entry WHERE actor_id = ?", Timestamp.class, actor);
        assertThat(occurredAt.toInstant()).isBetween(before, clock.instant().plusSeconds(1));
    }

    @Test
    void entriesOutliveTheSubmissionAndItsOwner() {
        UUID actor = UUID.randomUUID();
        try (ApiClient owner = SubmissionTestSupport.newUser(port, "Gone")) {
            UUID submission = SubmissionTestSupport.submit(owner, SubmissionTestSupport.RECIPE);
            transaction().executeWithoutResult(status -> {
                auditLog.record(
                        AuditActorKind.ADMIN,
                        actor,
                        AuditAction.SUBMISSION_VIEWED,
                        AuditTargetType.SUBMISSION,
                        submission);
                auditLog.record(
                        AuditActorKind.ADMIN,
                        actor,
                        AuditAction.RETRY_REQUESTED,
                        AuditTargetType.SUBMISSION,
                        submission);
            });
            List<AuditRow> before = auditEntriesFor(jdbc, submission);

            assertThat(owner.post("/api/v1/account/deletion", Map.of("password", SubmissionTestSupport.PASSWORD))
                            .status())
                    .isEqualTo(204);

            assertThat(jdbc.queryForObject("SELECT count(*) FROM submission WHERE id = ?", Integer.class, submission))
                    .isZero();
            assertThat(auditEntriesFor(jdbc, submission)).hasSize(2).isEqualTo(before);
        }
    }
}
