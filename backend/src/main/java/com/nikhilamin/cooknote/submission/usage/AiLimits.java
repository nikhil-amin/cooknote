package com.nikhilamin.cooknote.submission.usage;

import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Where the monthly budget and a user's daily limit stand now (012 data-model.md "Derived values",
 * research R8, R18). The month is the UTC calendar month.
 */
@Component
public class AiLimits {

    private static final Duration DAY = Duration.ofHours(24);

    private final AnalysisUsageRepository usages;
    private final AiProperties ai;
    private final Clock clock;

    public AiLimits(AnalysisUsageRepository usages, AiProperties ai, Clock clock) {
        this.usages = usages;
        this.ai = ai;
        this.clock = clock;
    }

    /** @param resumesAt the start of next month, when the spending counts from zero again */
    public record BudgetState(boolean reached, Instant resumesAt) {}

    /** @param availableAt when the oldest counted attempt leaves the window; set only when reached */
    public record DailyState(
            int limit, boolean reached, @Nullable Instant availableAt) {}

    /** 00:00 UTC on the 1st of the current month. */
    public Instant monthStart() {
        return start().toInstant();
    }

    private ZonedDateTime start() {
        return clock.instant()
                .atZone(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.DAYS)
                .withDayOfMonth(1);
    }

    public BudgetState budgetState() {
        ZonedDateTime start = start();
        boolean reached = usages.monthSpend(start.toInstant()).compareTo(ai.monthlyBudgetUsd()) >= 0;
        return new BudgetState(reached, start.plusMonths(1).toInstant());
    }

    public DailyState dailyState(UUID userId) {
        int limit = ai.dailyAttemptsPerUser();
        Instant since = clock.instant().minus(DAY);
        if (usages.dailyCount(userId, since) < limit) {
            return new DailyState(limit, false, null);
        }
        Instant availableAt = usages.oldestCounted(userId, since)
                .map(oldest -> oldest.plus(DAY))
                .orElse(null);
        return new DailyState(limit, true, availableAt);
    }
}
