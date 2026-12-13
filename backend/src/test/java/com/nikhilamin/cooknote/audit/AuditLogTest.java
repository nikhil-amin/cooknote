package com.nikhilamin.cooknote.audit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Clock;
import java.util.Arrays;
import java.util.UUID;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

/** The API of the audit log cannot carry user content (FR-019). */
class AuditLogTest {

    private final AuditRepository repository = mock(AuditRepository.class);
    private final AuditLog log = new AuditLog(repository, Clock.systemUTC());

    @Test
    void publicMethodsTakeOnlyEnumsIdsAndOneErrorCode() {
        for (Method method : AuditLog.class.getDeclaredMethods()) {
            if (!Modifier.isPublic(method.getModifiers())) {
                continue;
            }
            long strings = Arrays.stream(method.getParameterTypes())
                    .filter(type -> type == String.class)
                    .count();
            Assertions.assertThat(method.getParameterTypes())
                    .allMatch(type -> type.isEnum() || type == UUID.class || type == String.class);
            Assertions.assertThat(strings).isEqualTo(method.getName().equals("recordRefusal") ? 1 : 0);
        }
    }

    @Test
    void aReasonThatIsNotAnErrorCodeIsRefusedBeforeAnySql() {
        for (String reason : new String[] {"", "Not found", "not_found", "X".repeat(41), "CODE1"}) {
            assertThatThrownBy(() -> log.recordRefusal(
                            AuditActorKind.ADMIN, UUID.randomUUID(), AuditAction.RETRY_REQUESTED, null, null, reason))
                    .as(reason)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("A reason must be an error code.");
        }
        verifyNoInteractions(repository);
    }

    @Test
    void successWithAReasonAndRefusalWithoutOneAreRefused() {
        assertThatThrownBy(() -> log.write(
                        AuditActorKind.ADMIN,
                        UUID.randomUUID(),
                        AuditAction.SIGN_IN,
                        null,
                        null,
                        AuditOutcome.SUCCESS,
                        "SOME_CODE"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> log.write(
                        AuditActorKind.ADMIN,
                        UUID.randomUUID(),
                        AuditAction.SIGN_IN,
                        null,
                        null,
                        AuditOutcome.REFUSED,
                        null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void actorAndTargetMustBeConsistent() {
        assertThatThrownBy(() -> log.record(AuditActorKind.ADMIN, null, AuditAction.SIGN_IN, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() ->
                        log.record(AuditActorKind.BOOTSTRAP, UUID.randomUUID(), AuditAction.ADMIN_CREATED, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> log.record(
                        AuditActorKind.BOOTSTRAP, null, AuditAction.ADMIN_CREATED, AuditTargetType.ACCOUNT, null))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }
}
