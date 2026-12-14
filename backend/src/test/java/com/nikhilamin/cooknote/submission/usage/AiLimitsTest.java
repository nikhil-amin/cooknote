package com.nikhilamin.cooknote.submission.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.nikhilamin.cooknote.submission.analysis.AiProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 012 data-model.md "Derived values", research R8 and R18. */
class AiLimitsTest {

    private final AnalysisUsageRepository usages = mock(AnalysisUsageRepository.class);
    private final UUID user = UUID.randomUUID();

    private AiLimits limits(String now, String budget, int daily) {
        var ai = new AiProperties(
                "fake",
                null,
                "claude-haiku-5-5",
                4096,
                BigDecimal.ONE,
                BigDecimal.ONE,
                new BigDecimal(budget),
                daily,
                null);
        return new AiLimits(usages, ai, Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
    }

    @ParameterizedTest
    @CsvSource({
        "2026-11-30T23:59:59Z, 2026-11-01T00:00:00Z, 2026-12-01T00:00:00Z",
        "2026-12-01T00:00:00Z, 2026-12-01T00:00:00Z, 2027-01-01T00:00:00Z",
        "2026-12-01T00:00:01Z, 2026-12-01T00:00:00Z, 2027-01-01T00:00:00Z"
    })
    void theMonthIsTheUtcCalendarMonth(String now, String start, String resumes) {
        when(usages.monthSpend(Instant.parse(start))).thenReturn(BigDecimal.TEN);

        assertThat(limits(now, "5", 20).budgetState())
                .isEqualTo(new AiLimits.BudgetState(true, Instant.parse(resumes)));
    }

    @ParameterizedTest
    @CsvSource({"4.999999, 5.00, false", "5.000000, 5.00, true", "0, 0, true"})
    void theBudgetIsReachedAtItsAmount(String spent, String budget, boolean reached) {
        when(usages.monthSpend(Instant.parse("2026-12-01T00:00:00Z"))).thenReturn(new BigDecimal(spent));

        assertThat(limits("2026-12-14T10:00:00Z", budget, 20).budgetState().reached())
                .isEqualTo(reached);
    }

    @Test
    void theDailyLimitIsReachedAtItsCountAndEndsADayAfterTheOldest() {
        Instant since = Instant.parse("2026-12-13T10:00:00Z");
        Instant oldest = Instant.parse("2026-12-13T15:00:00Z");
        when(usages.oldestCounted(user, since)).thenReturn(Optional.of(oldest));
        AiLimits limits = limits("2026-12-14T10:00:00Z", "5", 3);

        when(usages.dailyCount(user, since)).thenReturn(2);
        assertThat(limits.dailyState(user)).isEqualTo(new AiLimits.DailyState(3, false, null));

        when(usages.dailyCount(user, since)).thenReturn(3);
        assertThat(limits.dailyState(user))
                .isEqualTo(new AiLimits.DailyState(3, true, Instant.parse("2026-12-14T15:00:00Z")));
    }
}
