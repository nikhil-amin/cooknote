package com.nikhilamin.cooknote.submission;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Analysis and retry settings (contracts/configuration.md, research R3, R8, R9, R11). Startup
 * fails with a message naming the setting if a duration is not positive, a count is negative, or
 * the lease is not longer than the analysis timeout.
 *
 * @param retryCooldown wait after a failure before the owner may retry (FR-016)
 * @param maxRetries owner retries allowed per submission (FR-017)
 * @param timeout an analysis taking longer fails as {@code TIMEOUT} (FR-013)
 * @param lease how long a claim lasts before recovery treats it as interrupted (FR-019)
 * @param maxRecoveries automatic recoveries before the submission becomes {@code FAILED} (FR-019)
 * @param fakeFailureSimulation honour {@code #fake:<mode>} lines (FR-011)
 * @param pollerEnabled test-only switch for the background poller and recovery schedule
 */
@ConfigurationProperties("cooknote.analysis")
public record SubmissionProperties(
        Duration retryCooldown,
        int maxRetries,
        Duration timeout,
        Duration lease,
        int maxRecoveries,
        boolean fakeFailureSimulation,
        boolean pollerEnabled) {

    static final String RETRY_COOLDOWN_SETTING = "COOKNOTE_SUBMISSION_RETRY_COOLDOWN";
    static final String MAX_RETRIES_SETTING = "COOKNOTE_SUBMISSION_MAX_RETRIES";
    static final String TIMEOUT_SETTING = "COOKNOTE_ANALYSIS_TIMEOUT";
    static final String LEASE_SETTING = "COOKNOTE_ANALYSIS_LEASE";
    static final String MAX_RECOVERIES_SETTING = "COOKNOTE_ANALYSIS_MAX_RECOVERIES";

    public SubmissionProperties {
        requirePositive(retryCooldown, RETRY_COOLDOWN_SETTING);
        requirePositive(timeout, TIMEOUT_SETTING);
        requirePositive(lease, LEASE_SETTING);
        requireNotNegative(maxRetries, MAX_RETRIES_SETTING);
        requireNotNegative(maxRecoveries, MAX_RECOVERIES_SETTING);
        if (lease.compareTo(timeout) <= 0) {
            throw new IllegalArgumentException(
                    LEASE_SETTING + " (" + lease + ") must be longer than " + TIMEOUT_SETTING + " (" + timeout + ").");
        }
    }

    private static void requirePositive(Duration value, String setting) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(setting + " must be a positive duration such as 30s or 2m.");
        }
    }

    private static void requireNotNegative(int value, String setting) {
        if (value < 0) {
            throw new IllegalArgumentException(setting + " must be 0 or more.");
        }
    }
}
