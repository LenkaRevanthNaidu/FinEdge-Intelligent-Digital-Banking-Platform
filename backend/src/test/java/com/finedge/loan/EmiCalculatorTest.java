package com.finedge.loan;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.loan.domain.EmiCalculator;
import com.finedge.loan.domain.EmiCalculator.Instalment;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EmiCalculatorTest {

    /** Known results of the standard EMI formula. */
    @ParameterizedTest
    @CsvSource({"100000,12.00,12,8884.88", "1000000,8.50,240,8678.23", "500000,9.00,60,10379.18"})
    void matchesKnownInstalments(BigDecimal amount, BigDecimal rate, int months, BigDecimal expected) {
        assertThat(EmiCalculator.instalment(amount, rate, months)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"100000,12.00,12", "10000,8.50,3", "9999999.99,8.50,240", "77777.77,9.00,37"})
    void scheduleRepaysExactlyThePrincipal(BigDecimal amount, BigDecimal rate, int months) {
        List<Instalment> schedule = EmiCalculator.schedule(amount, rate, months, LocalDate.of(2026, 1, 31));
        assertThat(schedule).hasSize(months);
        assertThat(schedule.stream().map(Instalment::principal).reduce(BigDecimal.ZERO, BigDecimal::add))
                .isEqualByComparingTo(amount);
        assertThat(schedule.getLast().balanceAfter()).isZero();
        assertThat(schedule).allSatisfy(line -> {
            assertThat(line.amount()).isEqualTo(line.principal().add(line.interest()));
            assertThat(line.principal()).isPositive();
        });
        // Rounding moves the last instalment by a little, never by a noticeable sum.
        assertThat(schedule.getLast().amount().subtract(schedule.getFirst().amount()).abs())
                .isLessThan(new BigDecimal("5.00"));
    }

    @Test
    void dueDatesFollowTheStartDayEvenAfterAShortMonth() {
        List<Instalment> schedule = EmiCalculator.schedule(new BigDecimal("10000"), new BigDecimal("12"), 3,
                LocalDate.of(2026, 1, 31));
        assertThat(schedule).extracting(Instalment::dueDate)
                .containsExactly(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 30));
    }
}
