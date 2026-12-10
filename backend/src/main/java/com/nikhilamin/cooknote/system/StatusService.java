package com.nikhilamin.cooknote.system;

import com.nikhilamin.cooknote.system.SystemStatusResponse.ComponentStatus;
import com.nikhilamin.cooknote.system.SystemStatusResponse.Components;
import com.nikhilamin.cooknote.system.SystemStatusResponse.OverallStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;

@Service
public class StatusService {

    private final DatabaseStatusCheck databaseStatusCheck;
    private final Clock clock;

    public StatusService(DatabaseStatusCheck databaseStatusCheck, Clock clock) {
        this.databaseStatusCheck = databaseStatusCheck;
        this.clock = clock;
    }

    public SystemStatusResponse currentStatus() {
        ComponentStatus database = isDatabaseUp() ? ComponentStatus.UP : ComponentStatus.DOWN;
        OverallStatus overall = database == ComponentStatus.UP ? OverallStatus.UP : OverallStatus.DEGRADED;
        Instant checkedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        return new SystemStatusResponse(overall, new Components(ComponentStatus.UP, database), checkedAt);
    }

    private boolean isDatabaseUp() {
        try {
            return databaseStatusCheck.isDatabaseUp();
        } catch (RuntimeException ex) {
            return false;
        }
    }
}
