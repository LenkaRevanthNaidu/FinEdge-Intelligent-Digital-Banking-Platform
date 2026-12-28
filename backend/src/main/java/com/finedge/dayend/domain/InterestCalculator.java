package com.finedge.dayend.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Interest for one day = closing balance × annual rate ÷ 365. */
public final class InterestCalculator {

    private static final BigDecimal DAYS_TIMES_PERCENT = BigDecimal.valueOf(36500);

    private InterestCalculator() {
    }

    /** Six decimals, because rounding every day to paise would give small balances nothing at all. */
    public static BigDecimal forOneDay(BigDecimal closingBalance, BigDecimal annualRatePercent) {
        return closingBalance.multiply(annualRatePercent).divide(DAYS_TIMES_PERCENT, 6, RoundingMode.HALF_UP);
    }
}
