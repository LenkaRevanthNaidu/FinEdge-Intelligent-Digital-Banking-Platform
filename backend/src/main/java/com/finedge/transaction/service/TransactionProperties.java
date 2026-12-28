package com.finedge.transaction.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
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
        @NotNull ZoneId bankZone) {
}
