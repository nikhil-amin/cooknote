package com.nikhilamin.cooknote.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.system.SystemStatusResponse.ComponentStatus;
import com.nikhilamin.cooknote.system.SystemStatusResponse.OverallStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StatusServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:15:30Z");

    private DatabaseStatusCheck databaseCheck;
    private StatusService service;

    @BeforeEach
    void setUp() {
        databaseCheck = mock(DatabaseStatusCheck.class);
        service = new StatusService(databaseCheck, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void reportsUpWhenDatabaseCheckPasses() {
        when(databaseCheck.isDatabaseUp()).thenReturn(true);

        SystemStatusResponse status = service.currentStatus();

        assertThat(status.status()).isEqualTo(OverallStatus.UP);
        assertThat(status.components().backend()).isEqualTo(ComponentStatus.UP);
        assertThat(status.components().database()).isEqualTo(ComponentStatus.UP);
        assertThat(status.checkedAt()).isEqualTo(NOW);
    }

    @Test
    void reportsDegradedWhenDatabaseCheckFails() {
        when(databaseCheck.isDatabaseUp()).thenReturn(false);

        SystemStatusResponse status = service.currentStatus();

        assertThat(status.status()).isEqualTo(OverallStatus.DEGRADED);
        assertThat(status.components().backend()).isEqualTo(ComponentStatus.UP);
        assertThat(status.components().database()).isEqualTo(ComponentStatus.DOWN);
        assertThat(status.checkedAt()).isEqualTo(NOW);
    }

    @Test
    void reportsDegradedWhenDatabaseCheckThrows() {
        when(databaseCheck.isDatabaseUp()).thenThrow(new IllegalStateException("boom"));

        SystemStatusResponse status = service.currentStatus();

        assertThat(status.status()).isEqualTo(OverallStatus.DEGRADED);
        assertThat(status.components().backend()).isEqualTo(ComponentStatus.UP);
        assertThat(status.components().database()).isEqualTo(ComponentStatus.DOWN);
    }

    @Test
    void checkedAtComesFromInjectedClockTruncatedToSeconds() {
        when(databaseCheck.isDatabaseUp()).thenReturn(true);
        Instant withNanos = Instant.parse("2026-12-09T10:15:30.987654321Z");
        StatusService preciseService = new StatusService(databaseCheck, Clock.fixed(withNanos, ZoneOffset.UTC));

        assertThat(preciseService.currentStatus().checkedAt()).isEqualTo(NOW);
    }
}
