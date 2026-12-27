package com.finedge.auth.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of finedge.security.* in application.yml. A bad value stops startup. */
@Validated
@ConfigurationProperties("finedge.security")
public record SecurityProperties(
        @NotBlank String jwtSecret,
        @NotBlank String issuer,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        boolean refreshCookieSecure,
        @Min(1) int maxFailedLogins,
        @NotNull Duration lockDuration) {

    /** Records print every field by default, which would leak the secret into logs. */
    @Override
    public String toString() {
        return "SecurityProperties[issuer=" + issuer + ", jwtSecret=***]";
    }
}
