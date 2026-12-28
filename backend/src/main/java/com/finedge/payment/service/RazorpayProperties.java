package com.finedge.payment.service;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed view of finedge.razorpay.* in application.yml. Without keys the bank runs and only "Add money" is off.
 * FinEdge is a simulation, so a live key, which could charge real money, stops the application from starting.
 */
@Validated
@ConfigurationProperties("finedge.razorpay")
public record RazorpayProperties(
        String keyId,
        String keySecret,
        String webhookSecret,
        @NotNull URI baseUrl,
        @NotNull @Positive BigDecimal minimumAmount,
        @NotNull @Positive BigDecimal maximumAmount,
        @NotNull @Positive BigDecimal maximumInstalment) {

    private static final String TEST_KEY_PREFIX = "rzp_test_";

    public RazorpayProperties {
        keyId = clean(keyId);
        keySecret = clean(keySecret);
        webhookSecret = clean(webhookSecret);
        // The messages never repeat a key, because they end up in log files.
        if (!keyId.isEmpty() && !keyId.startsWith(TEST_KEY_PREFIX)) {
            throw new IllegalArgumentException("RAZORPAY_KEY_ID must be a test key that starts with "
                    + TEST_KEY_PREFIX + ". FinEdge never accepts live keys.");
        }
        if (keyId.isEmpty() != keySecret.isEmpty()) {
            throw new IllegalArgumentException("Set both RAZORPAY_KEY_ID and RAZORPAY_KEY_SECRET, or neither.");
        }
    }

    public boolean enabled() {
        return !keyId.isEmpty();
    }

    /** A record prints every field by default. These are secrets. */
    @Override
    public String toString() {
        return "RazorpayProperties[enabled=" + enabled() + "]";
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
