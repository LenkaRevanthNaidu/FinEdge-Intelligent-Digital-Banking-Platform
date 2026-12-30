package com.finedge.auth.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.email-confirmation.* in application.yml. */
@Validated
@ConfigurationProperties("finedge.email-confirmation")
public record EmailConfirmationProperties(
        @NotNull Duration validFor,
        @Min(1) int maxAttempts,
        @NotNull Duration resendAfter,
        @Min(1) int maxPerDay,
        @Min(1) int maxPerDayForAll,
        boolean showCode) {
}
