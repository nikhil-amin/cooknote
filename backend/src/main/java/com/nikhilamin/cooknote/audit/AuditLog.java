package com.nikhilamin.cooknote.audit;

import java.time.Clock;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only writer of the audit log (FR-018–FR-020, 009 research R11).
 *
 * <p>The only things that can be passed in are enums, IDs and an error code, so no submission text,
 * failure detail, username or password can reach an entry (FR-019).
 *
 * <p>A success is written in the caller's transaction, so the action and its entry commit or roll
 * back together. A refusal is written in its own transaction, because refusing rolls the caller's
 * back.
 */
@Service
public class AuditLog {

    private static final Pattern ERROR_CODE = Pattern.compile("[A-Z_]{1,40}");

    private final AuditRepository repository;
    private final Clock clock;

    public AuditLog(AuditRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** An action that happened. Fails unless the caller has a transaction open. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(
            AuditActorKind actorKind,
            @Nullable UUID actorId,
            AuditAction action,
            @Nullable AuditTargetType targetType,
            @Nullable UUID targetId) {
        write(actorKind, actorId, action, targetType, targetId, AuditOutcome.SUCCESS, null);
    }

    /** An action that was refused, with the error code that says why. Kept even if the caller rolls back. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordRefusal(
            AuditActorKind actorKind,
            @Nullable UUID actorId,
            AuditAction action,
            @Nullable AuditTargetType targetType,
            @Nullable UUID targetId,
            String reason) {
        write(actorKind, actorId, action, targetType, targetId, AuditOutcome.REFUSED, reason);
    }

    /** Checks the same rules as the table, before any SQL. */
    void write(
            AuditActorKind actorKind,
            @Nullable UUID actorId,
            AuditAction action,
            @Nullable AuditTargetType targetType,
            @Nullable UUID targetId,
            AuditOutcome outcome,
            @Nullable String reason) {
        require((actorKind == AuditActorKind.ADMIN) == (actorId != null), "Only an administrator has an actor ID.");
        require((targetType == null) == (targetId == null), "A target needs both a type and an ID.");
        require(
                (outcome == AuditOutcome.REFUSED) == (reason != null),
                "Only a refusal has a reason, and it needs one.");
        // The value is not echoed: it is exactly what must not end up in a log.
        require(reason == null || ERROR_CODE.matcher(reason).matches(), "A reason must be an error code.");
        repository.insert(
                UUID.randomUUID(), clock.instant(), actorKind, actorId, action, targetType, targetId, outcome, reason);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
