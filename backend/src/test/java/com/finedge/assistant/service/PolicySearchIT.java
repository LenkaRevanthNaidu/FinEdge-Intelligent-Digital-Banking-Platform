package com.finedge.assistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.AbstractIT;
import com.finedge.assistant.domain.Source;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/** Uses the real embedding model and pgvector. If a policy text changes, this shows whether it is still found. */
class PolicySearchIT extends AbstractIT {

    @Autowired
    private PolicyIndex policies;

    @Autowired
    private PolicyLibrary library;

    /** Words that differ from the policy on purpose: "penalty" is not in the text about the late fee. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            What is the penalty if I miss my loan payment?      | Late payment and late fee
            How much can I send in one day?                     | Transfer limits
            Why do you ask me for an OTP?                       | When a one-time code is needed
            How do I calculate my EMI?                          | What an EMI is and how it is calculated
            home loan rate                                      | Loan products and interest rates
            Which papers do I need to prove who I am?           | Documents for KYC
            I sent cash to the wrong guy, can I get it back?    | Money sent to the wrong person
            Do I earn anything on my savings?                   | Savings interest
            my account is blocked                               | Frozen accounts
            Which things can the AI assistant do?               | What the AI assistant can and cannot do
            """)
    void findsTheRightSectionByMeaning(String question, String section) {
        assertThat(policies.search(question, null)).extracting(Source::section).contains(section);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Who won the cricket world cup?", "Give me a recipe for biryani", "asdf qwer",
            "Write a poem about the sea"})
    void findsNothingForOtherTopics(String question) {
        assertThat(policies.search(question, null)).isEmpty();
    }

    @Test
    void aFollowUpUsesTheQuestionBeforeIt() {
        assertThat(policies.search("And when is it added?", "What is the late fee?"))
                .extracting(Source::section).contains("Late payment and late fee");
    }

    @Test
    void aNewTopicIsNotMixedWithTheQuestionBeforeIt() {
        assertThat(policies.search("How much can I send in one day?", "What is the late fee for a loan?"))
                .extracting(Source::section).startsWith("Transfer limits").doesNotContain("Late payment and late fee");
    }

    @Test
    void theNumbersComeFromTheSettings() {
        String limits = library.chunks().stream().map(chunk -> chunk.getText())
                .filter(text -> text.contains("Transfer limits")).findFirst().orElseThrow();
        assertThat(limits).contains("₹1,00,000", "₹2,00,000 a day");
        assertThat(library.fillIn("{time:finedge.transactions.otp.valid-for}, "
                + "{time:finedge.transactions.otp.new-beneficiary-for}, {share:finedge.loans.max-emi-share-of-income}%"))
                .isEqualTo("5 minutes, 24 hours, 50%");
        assertThat(library.chunks()).noneMatch(chunk -> chunk.getText().contains("{"));
    }

    @Test
    void embedsTheDocumentsAgainOnlyWhenTheyChanged() {
        List<String> before = ids();
        assertThat(before).hasSameSizeAs(library.chunks());
        policies.refresh();
        assertThat(ids()).isEqualTo(before);

        jdbc.sql("update document_chunks set metadata = metadata || '{\"fingerprint\": \"old\"}'").update();
        policies.refresh();
        assertThat(ids()).hasSameSizeAs(before).doesNotContainAnyElementsOf(before);
    }

    private List<String> ids() {
        return jdbc.sql("select id::text from document_chunks order by id").query(String.class).list();
    }
}
