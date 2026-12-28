package com.finedge.dayend.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.day-end.* in application.yml. DayEndScheduler reads the other two settings. */
@Validated
@ConfigurationProperties("finedge.day-end")
public record DayEndProperties(
        @NotNull @PositiveOrZero BigDecimal savingsAnnualRate,
        boolean simulationEnabled,
        @Positive int maxDaysPerRequest) {
}
