package com.finedge.transaction.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.transactions.* in application.yml. bankZone decides when a new day starts. */
@Validated
@ConfigurationProperties("finedge.transactions")
public record TransactionProperties(
        @NotNull @Positive BigDecimal transferLimit,
        @NotNull @Positive BigDecimal dailyTransferLimit,
        @NotNull @Positive BigDecimal depositLimit,
        @NotNull ZoneId bankZone,
        @NotNull @Valid Otp otp) {

    /** When a transfer needs a one-time code, and how careful the bank is with codes. */
    public record Otp(
            @NotNull @Positive BigDecimal largeAmount,
            @NotNull Duration newBeneficiaryFor,
            @NotNull Duration validFor,
            @Min(1) int maxAttempts,
            @Min(1) int maxCodes,
            @NotNull Duration maxCodesWindow,
            boolean showCode) {
    }
}
