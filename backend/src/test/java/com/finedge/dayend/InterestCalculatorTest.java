package com.finedge.dayend;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.dayend.domain.InterestCalculator;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class InterestCalculatorTest {

    @Test
    void oneDayIsTheYearDividedBy365() {
        assertThat(forOneDay("36500.00")).isEqualByComparingTo("3.000000");
        assertThat(forOneDay("100000.00")).isEqualByComparingTo("8.219178");
    }

    @Test
    void keepsPartsOfAPaisaSoSmallBalancesEarnToo() {
        BigDecimal oneDay = forOneDay("50.00");
        assertThat(oneDay).isEqualByComparingTo("0.004110");
        assertThat(oneDay.multiply(BigDecimal.valueOf(31))).isGreaterThan(new BigDecimal("0.12"));
    }

    private static BigDecimal forOneDay(String balance) {
        return InterestCalculator.forOneDay(new BigDecimal(balance), new BigDecimal("3.00"));
    }
}
