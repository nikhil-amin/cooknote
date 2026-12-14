package com.nikhilamin.cooknote.submission.usage;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The estimated cost of one attempt in US dollars (012 research R9). */
public final class CostCalculator {

    private CostCalculator() {}

    /** Input tokens assumed when the provider never said: characters over 3, rounded up (R6). */
    public static int estimatedInputTokens(int characters) {
        return Math.ceilDiv(characters, 3);
    }

    /** Tokens times the price per million of each, half-up to 6 decimal places. */
    public static BigDecimal cost(
            int inputTokens, int outputTokens, BigDecimal inputPricePerMtok, BigDecimal outputPricePerMtok) {
        return inputPricePerMtok
                .multiply(BigDecimal.valueOf(inputTokens))
                .add(outputPricePerMtok.multiply(BigDecimal.valueOf(outputTokens)))
                .movePointLeft(6)
                .setScale(6, RoundingMode.HALF_UP);
    }
}
