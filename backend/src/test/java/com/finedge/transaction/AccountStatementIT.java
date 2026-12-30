package com.finedge.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.test.web.servlet.ResultActions;

class AccountStatementIT extends BankingIT {

    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Test
    void addsUpAndStartsWithTheBalanceFromBefore() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("0");
        moveToTheLastSecondOfYesterday(asha.accountId());
        addBeneficiary(asha, ravi.accountNumber());
        transfer(asha, ravi.accountNumber(), newKey(), "250.75").andExpect(status().isCreated());
        deposit(asha, newKey(), "40.00").andExpect(status().isCreated());

        String today = text(statement(asha, asha.authorization(), TODAY, TODAY).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"FinEdge-statement-%s-to-%s.pdf\"".formatted(TODAY, TODAY))));
        assertThat(today).contains("INR 1,000.00", "INR 40.00", "INR 250.75", "INR 789.25", "Rent");

        LocalDate yesterday = TODAY.minusDays(1);
        assertThat(text(statement(asha, asha.authorization(), yesterday, yesterday)))
                .contains("INR 0.00", "INR 1,000.00").doesNotContain("Rent");
        assertThat(text(statement(asha, asha.authorization(), yesterday.minusDays(1), yesterday.minusDays(1))))
                .contains("No transactions in this period.");
    }

    @Test
    void onlyTheOwnerGetsIt() throws Exception {
        Holder asha = holder("0");
        statement(asha, newCustomer(), TODAY, TODAY).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        statement(asha, asha.employee().authorization(), TODAY, TODAY).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @CsvSource({"1, 2, INVALID_DATE_RANGE", "0, -1, DATE_IN_FUTURE", "366, 0, PERIOD_TOO_LONG"})
    void refusesAPeriodThatMakesNoSense(int startedDaysAgo, int endedDaysAgo, String code) throws Exception {
        String customer = newCustomer();
        getJson("/api/v1/accounts/00000000-0000-0000-0000-000000000001/statement?from=" + TODAY.minusDays(startedDaysAgo)
                + "&to=" + TODAY.minusDays(endedDaysAgo), customer)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(code));
    }

    /** Yesterday in India. The ledger's own trigger refuses every change, so it is off for this one statement. */
    private void moveToTheLastSecondOfYesterday(String accountId) {
        jdbc.sql("""
                alter table ledger_entries disable trigger trg_ledger_entries_append_only;
                update ledger_entries set created_at = timestamp '%s 00:00' at time zone 'Asia/Kolkata' - interval '1 second'
                where account_id = '%s';
                alter table ledger_entries enable trigger trg_ledger_entries_append_only"""
                .formatted(TODAY, accountId)).update();
    }

    private ResultActions statement(Holder of, String authorization, LocalDate from, LocalDate to) throws Exception {
        return getJson("/api/v1/accounts/%s/statement?from=%s&to=%s".formatted(of.accountId(), from, to),
                authorization);
    }

    private static String text(ResultActions answer) throws Exception {
        try (PdfReader reader = new PdfReader(answer.andReturn().getResponse().getContentAsByteArray())) {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }
}
