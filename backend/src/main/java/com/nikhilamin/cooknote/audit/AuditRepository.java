package com.nikhilamin.cooknote.audit;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Inserts audit entries. There is deliberately no update, delete or read: the log is append-only,
 * the database enforces it, and the MVP has no viewer (009 research R11).
 */
@Repository
public class AuditRepository {

    private final JdbcClient jdbc;

    public AuditRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(
            UUID id,
            Instant occurredAt,
            AuditActorKind actorKind,
            @Nullable UUID actorId,
            AuditAction action,
            @Nullable AuditTargetType targetType,
            @Nullable UUID targetId,
            AuditOutcome outcome,
            @Nullable String reason) {
        jdbc.sql("""
                        INSERT INTO audit_entry (id, occurred_at, actor_kind, actor_id, action, target_type,
                                                 target_id, outcome, reason)
                        VALUES (:id, :occurredAt, :actorKind, :actorId, :action, :targetType,
                                :targetId, :outcome, :reason)
                        """)
                .param("id", id)
                .param("occurredAt", occurredAt.atOffset(ZoneOffset.UTC))
                .param("actorKind", actorKind.name())
                .param("actorId", actorId)
                .param("action", action.name())
                .param("targetType", targetType == null ? null : targetType.name())
                .param("targetId", targetId)
                .param("outcome", outcome.name())
                .param("reason", reason)
                .update();
    }
}
