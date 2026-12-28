package com.finedge.loan.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * EMI means equated monthly instalment: the same amount every month. With principal P, monthly rate r
 * and n months it is P × r × (1 + r)^n / ((1 + r)^n − 1).
 */
public final class EmiCalculator {

    public record Instalment(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest,
                             BigDecimal amount, BigDecimal balanceAfter) {
    }

    /** 34 digits while calculating. Only results are rounded to paise. */
    private static final MathContext PRECISE = MathContext.DECIMAL128;
    private static final BigDecimal MONTHS_TIMES_PERCENT = BigDecimal.valueOf(1200);

    private EmiCalculator() {
    }

    public static BigDecimal instalment(BigDecimal principal, BigDecimal annualRatePercent, int months) {
        BigDecimal rate = monthlyRate(annualRatePercent);
        BigDecimal growth = BigDecimal.ONE.add(rate).pow(months, PRECISE);
        return money(principal.multiply(rate).multiply(growth).divide(growth.subtract(BigDecimal.ONE), PRECISE));
    }

    /** Interest is due on what is still owed, so its share shrinks every month. */
    public static List<Instalment> schedule(BigDecimal principal, BigDecimal annualRatePercent, int months,
                                            LocalDate startDate) {
        BigDecimal rate = monthlyRate(annualRatePercent);
        BigDecimal emi = instalment(principal, annualRatePercent, months);
        List<Instalment> schedule = new ArrayList<>();
        BigDecimal owed = principal.setScale(2, RoundingMode.UNNECESSARY);
        for (int number = 1; number <= months; number++) {
            BigDecimal interest = money(owed.multiply(rate));
            // The last instalment pays exactly what is left, which absorbs all earlier rounding.
            BigDecimal principalPart = number == months ? owed : emi.subtract(interest);
            owed = owed.subtract(principalPart);
            // Always counted from the start date, so a loan of 31 January is due on 28 February, then 31 March.
            schedule.add(new Instalment(number, startDate.plusMonths(number), principalPart, interest,
                    principalPart.add(interest), owed));
        }
        return schedule;
    }

    private static BigDecimal monthlyRate(BigDecimal annualRatePercent) {
        return annualRatePercent.divide(MONTHS_TIMES_PERCENT, PRECISE);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
