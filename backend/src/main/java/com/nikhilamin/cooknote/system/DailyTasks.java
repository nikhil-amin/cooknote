package com.nikhilamin.cooknote.system;

import com.nikhilamin.cooknote.account.LoginThrottle;
import com.nikhilamin.cooknote.admin.AdminRetryThrottle;
import com.nikhilamin.cooknote.photo.PhotoSweeper;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;

/**
 * The once-a-day work on AWS Lambda, where no timers run (decision 0026): what the timers do
 * elsewhere (expired sessions, the photo sweep, old sign-in counts). An EventBridge schedule starts it
 * every night. There is no nightly backup on Lambda (the owner's choice, decision 0029); Neon keeps its
 * own short history. Each step runs even if one before it failed; the result says which failed.
 */
public class DailyTasks {

    private static final Logger log = LoggerFactory.getLogger(DailyTasks.class);

    private final JdbcIndexedSessionRepository sessions;
    private final PhotoSweeper photoSweeper;
    private final LoginThrottle loginThrottle;
    private final AdminRetryThrottle adminRetryThrottle;
    private final Clock clock;

    public DailyTasks(
            JdbcIndexedSessionRepository sessions,
            PhotoSweeper photoSweeper,
            LoginThrottle loginThrottle,
            AdminRetryThrottle adminRetryThrottle,
            Clock clock) {
        this.sessions = sessions;
        this.photoSweeper = photoSweeper;
        this.loginThrottle = loginThrottle;
        this.adminRetryThrottle = adminRetryThrottle;
        this.clock = clock;
    }

    /** Step name to "ok" or "failed", in the order they ran. */
    public Map<String, String> runAll() {
        Map<String, String> result = new LinkedHashMap<>();
        step(result, "sessions", sessions::cleanUpExpiredSessions);
        step(result, "photos", () -> photoSweeper.sweep(clock.instant()));
        step(result, "throttles", () -> {
            loginThrottle.removeStale();
            adminRetryThrottle.removeStale();
        });
        return result;
    }

    private static void step(Map<String, String> result, String name, Step step) {
        try {
            step.run();
            result.put(name, "ok");
        } catch (RuntimeException ex) {
            log.error("Daily task step '{}' failed", name, ex);
            result.put(name, "failed");
        }
    }

    @FunctionalInterface
    private interface Step {
        void run();
    }
}
