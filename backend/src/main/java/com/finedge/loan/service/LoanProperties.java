package com.finedge.loan.service;

import com.finedge.loan.domain.LoanType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.loans.* in application.yml. Changing a rate affects new applications only. */
@Validated
@ConfigurationProperties("finedge.loans")
public record LoanProperties(
        @NotNull ZoneId bankZone,
        @NotNull @Positive BigDecimal minimumAmount,
        @NotNull @Positive @DecimalMax("1.00") BigDecimal maxEmiShareOfIncome,
        @NotNull Map<LoanType, @Valid Product> products) {

    public record Product(@NotNull @Positive BigDecimal annualRate, @NotNull @Positive BigDecimal maxAmount,
                          @Positive int maxMonths) {
    }

    public LoanProperties {
        if (products == null || products.size() != LoanType.values().length) {
            throw new IllegalArgumentException("finedge.loans.products must describe every loan type");
        }
    }
}
