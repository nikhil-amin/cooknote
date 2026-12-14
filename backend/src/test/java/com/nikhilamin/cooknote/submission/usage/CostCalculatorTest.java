package com.nikhilamin.cooknote.submission.usage;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** 012 research R9, data-model.md analysis_usage.estimated_cost_usd. */
class CostCalculatorTest {

    private static BigDecimal cost(int input, int output, String inputPrice, String outputPrice) {
        return CostCalculator.cost(input, output, new BigDecimal(inputPrice), new BigDecimal(outputPrice));
    }

    @Test
    void pricesInputAndOutputPerMillionTokensToSixPlaces() {
        assertThat(cost(2_000, 4_096, "0.10", "0.50")).isEqualTo(new BigDecimal("0.002248"));
        assertThat(cost(1_000_000, 1_000_000, "0.10", "0.50")).isEqualTo(new BigDecimal("0.600000"));
    }

    @Test
    void roundsHalfUp() {
        assertThat(cost(5, 0, "0.10", "0")).isEqualTo(new BigDecimal("0.000001"));
        assertThat(cost(4, 0, "0.10", "0")).isEqualTo(new BigDecimal("0.000000"));
    }

    @Test
    void zeroPricesCostNothing() {
        assertThat(cost(5_000, 5_000, "0", "0")).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void largeCountsDoNotOverflow() {
        assertThat(cost(Integer.MAX_VALUE, Integer.MAX_VALUE, "100", "100"))
                .isEqualByComparingTo(new BigDecimal("429496.729400"));
    }
}
