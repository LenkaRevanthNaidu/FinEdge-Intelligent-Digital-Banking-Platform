package com.finedge.fraud.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.fraud.* in application.yml, so the rules can be tuned without changing code. */
@Validated
@ConfigurationProperties("finedge.fraud")
public record FraudProperties(
        @Positive int alertScore,
        @Positive int highSeverityScore,
        @NotNull @Valid HighValue highValue,
        @NotNull @Valid Velocity velocity,
        @NotNull @Valid NewBeneficiary newBeneficiary,
        @NotNull @Valid EmptiedAccount emptiedAccount) {

    public record HighValue(@NotNull @Positive BigDecimal amount, @Positive int points) {
    }

    public record Velocity(@Positive int transfers, @NotNull Duration window, @Positive int points) {
    }

    public record NewBeneficiary(@NotNull Duration addedWithin, @NotNull @Positive BigDecimal minimumAmount,
                                 @Positive int points) {
    }

    public record EmptiedAccount(@NotNull @Positive BigDecimal remainingShare,
                                 @NotNull @Positive BigDecimal minimumAmount, @Positive int points) {
    }
}
