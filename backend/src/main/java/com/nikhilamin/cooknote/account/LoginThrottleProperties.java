package com.nikhilamin.cooknote.account;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Login throttling limits (FR-014, research R13). All values must be positive. */
@ConfigurationProperties("cooknote.login-throttle")
public record LoginThrottleProperties(
        int maxFailuresPerUsername, int maxFailuresPerClient, Duration failureWindow, Duration blockDuration) {

    public LoginThrottleProperties {
        if (maxFailuresPerUsername <= 0) {
            throw new IllegalArgumentException("COOKNOTE_LOGIN_MAX_FAILURES_PER_USERNAME must be a positive number.");
        }
        if (maxFailuresPerClient <= 0) {
            throw new IllegalArgumentException("COOKNOTE_LOGIN_MAX_FAILURES_PER_CLIENT must be a positive number.");
        }
        if (failureWindow == null || failureWindow.isZero() || failureWindow.isNegative()) {
            throw new IllegalArgumentException("COOKNOTE_LOGIN_FAILURE_WINDOW must be a positive duration.");
        }
        if (blockDuration == null || blockDuration.isZero() || blockDuration.isNegative()) {
            throw new IllegalArgumentException("COOKNOTE_LOGIN_BLOCK_DURATION must be a positive duration.");
        }
    }
}
