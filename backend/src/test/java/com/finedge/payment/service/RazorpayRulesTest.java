package com.finedge.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class RazorpayRulesTest {

    @Test
    void liveKeyIsRefusedWithoutRepeatingIt() {
        assertThatThrownBy(() -> keys("rzp_live_abc123", "hidden-secret")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("never accepts live keys")
                .hasMessageNotContaining("abc123").hasMessageNotContaining("hidden-secret");
    }

    @Test
    void keysAreOptionalButComeInPairs() {
        assertThat(keys("", "").enabled()).isFalse();
        assertThat(keys(null, null).enabled()).isFalse();
        assertThat(keys(" rzp_test_abc ", "secret").keyId()).isEqualTo("rzp_test_abc");
        assertThatThrownBy(() -> keys("rzp_test_abc", "")).isInstanceOf(IllegalArgumentException.class);
        assertThat(keys("rzp_test_abc", "hidden-secret").toString()).doesNotContain("hidden-secret");
    }

    /** Expected value made with OpenSSL, so the code is not only compared with itself. */
    @Test
    void signatureFollowsTheStandard() {
        byte[] message = "order_1|pay_1".getBytes(StandardCharsets.UTF_8);
        String expected = "52115a0d3400de9e86aade1f1b6eba9e8974604f4e267a9e9a16633a4c8dd2cb";
        assertThat(RazorpaySignature.matches(message, "secret", expected)).isTrue();
        assertThat(RazorpaySignature.matches(message, "other", expected)).isFalse();
        assertThat(RazorpaySignature.matches(message, "secret", null)).isFalse();
    }

    @Test
    void rupeesBecomeWholePaise() {
        assertThat(SettlementService.toPaise(new BigDecimal("1500.50"))).isEqualTo(150050);
        assertThatThrownBy(() -> SettlementService.toPaise(new BigDecimal("1.001"))).isInstanceOf(ArithmeticException.class);
    }

    private static RazorpayProperties keys(String id, String secret) {
        return new RazorpayProperties(id, secret, "", URI.create("http://localhost"), BigDecimal.ONE, BigDecimal.TEN,
                BigDecimal.TEN);
    }
}
