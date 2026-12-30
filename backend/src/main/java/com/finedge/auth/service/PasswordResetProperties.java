package com.finedge.auth.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.password-reset.* in application.yml. websiteUrl is the start of the link in the mail. */
@Validated
@ConfigurationProperties("finedge.password-reset")
public record PasswordResetProperties(
        @NotNull URI websiteUrl,
        @NotNull Duration validFor,
        @Min(1) int maxPerHour) {
}
