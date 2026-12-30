package com.finedge.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PersonalDataTest {

    @ParameterizedTest
    @CsvSource({
            "Is 100000000017 my account?,           Is [hidden number] my account?",
            "Card 4111 1111-1111 1111 is lost,      Card [hidden number] is lost",
            "Call me on +91 98765 43210,            Call me on [hidden number]",
            "Write to asha.rao@test.co.in please,   Write to [hidden email] please",
            "My passport SIM1234567 expired,        My passport [hidden number] expired",
            "PAN ABCDE1234F,                        PAN [hidden number]"})
    void hidesPersonalNumbers(String typed, String masked) {
        assertThat(PersonalData.mask(typed)).isEqualTo(masked);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Can I send 200000 rupees?", "EMI for 1000000 over 240 months at 8.50%",
            "Is ₹1,00,00,000 too much?", "What is KYC2024?"})
    void keepsAmounts(String typed) {
        assertThat(PersonalData.mask(typed)).isEqualTo(typed);
    }

    @Test
    void survivesVeryLongText() {
        assertThat(PersonalData.mask("1 ".repeat(100_000).strip())).isEqualTo("[hidden number]");
        assertThat(PersonalData.mask("a@b" + ".c".repeat(100_000))).isEqualTo("[hidden email]");
    }
}
