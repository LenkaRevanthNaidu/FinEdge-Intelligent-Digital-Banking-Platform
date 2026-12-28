package com.finedge.loan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.util.Collections;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class LoanIT extends BankingIT {

    @Test
    void loanLivesFromApplicationToLastInstalment() throws Exception {
        Holder asha = holder("1000.00");
        Employee officer = newStaff("LOAN_OFFICER");
        String id = read(apply(asha, "30000", 3, "50000").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.monthlyInstalment").value("10200.66")).andReturn(), "$.id");
        assertThat(balance(asha)).isEqualByComparingTo("1000.00");
        getJson("/api/v1/loans/review?size=100", officer.authorization()).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.id == '" + id + "')].customerName", hasItem("Asha Rao")));

        approve(id, officer).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.schedule.length()").value(3))
                .andExpect(jsonPath("$.outstandingPrincipal").value("30000.00"));
        assertThat(balance(asha)).isEqualByComparingTo("31000.00");

        pay(asha, id, 2).andExpect(jsonPath("$.code").value("EARLIER_INSTALMENT_UNPAID"));
        pay(asha, id, 1).andExpect(status().isOk());
        pay(asha, id, 1).andExpect(status().isOk());   // the repeat collects nothing
        assertThat(balance(asha)).isEqualByComparingTo("20799.34");
        pay(asha, id, 2).andExpect(status().isOk());
        pay(asha, id, 3).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.outstandingPrincipal").value("0.00"));
        pay(asha, id, 4).andExpect(status().isNotFound());

        getJson("/api/v1/reports/reconciliation", admin()).andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.sumOfAllBalances").value("0.00"));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Loan approved")))
                .andExpect(jsonPath("$.items[*].title", hasItem("Loan fully repaid"))));
    }

    @Test
    void eligibilityCountsEveryInstalment() throws Exception {
        Holder asha = holder("0");
        apply(asha, "30000", 3, "20000").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));
        apply(asha, "9999.99", 3, "50000").andExpect(jsonPath("$.code").value("LOAN_AMOUNT_NOT_ALLOWED"));
        apply(asha, "30000", 61, "50000").andExpect(jsonPath("$.code").value("LOAN_TERM_NOT_ALLOWED"));

        String id = read(apply(asha, "30000", 3, "30000").andExpect(status().isCreated()).andReturn(), "$.id");
        apply(asha, "10000", 12, "30000").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAN_ALREADY_PENDING"));
        approve(id, newStaff("LOAN_OFFICER")).andExpect(status().isOk());
        // 10,200.66 of the allowed 15,000 is now used. A second loan of the same size no longer fits.
        apply(asha, "30000", 3, "30000").andExpect(jsonPath("$.code").value("NOT_ELIGIBLE"));
    }

    @Test
    void customerWithoutKycCannotApply() throws Exception {
        Holder other = holder("0");
        postJson("/api/v1/loans", newCustomer(), body(other.accountId(), "30000", 3, "50000"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
    }

    @Test
    void onlyOfficersDecideAndStrangersSeeNothing() throws Exception {
        Holder asha = holder("0");
        Holder ravi = holder("0");
        String id = read(apply(asha, "30000", 3, "50000").andReturn(), "$.id");
        String path = "/api/v1/loans/" + id;
        postJson(path + "/approve", asha.authorization(), "").andExpect(status().isForbidden());
        postJson(path + "/approve", admin(), "").andExpect(status().isForbidden());
        getJson("/api/v1/loans/review", asha.authorization()).andExpect(status().isForbidden());
        getJson(path, ravi.authorization()).andExpect(status().isNotFound());
        getJson(path, asha.authorization()).andExpect(status().isOk());
        pay(ravi, id, 1).andExpect(status().isNotFound());
        postJson("/api/v1/loans", asha.authorization(), body(ravi.accountId(), "30000", 3, "50000"))
                .andExpect(status().isNotFound());

        Employee officer = newStaff("LOAN_OFFICER");
        postJson(path + "/reject", officer.authorization(), "{\"reason\":\"Income not proven\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));
        approve(id, officer).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LOAN_ALREADY_DECIDED"));
        assertThat(balance(asha)).isZero();
    }

    @Test
    void frozenAccountStopsThePayOutAndKeepsTheApplication() throws Exception {
        Holder asha = holder("0");
        String id = read(apply(asha, "30000", 3, "50000").andReturn(), "$.id");
        setAccountStatus(asha, "FROZEN").andExpect(status().isOk());
        approve(id, newStaff("LOAN_OFFICER")).andExpect(status().isUnprocessableEntity());
        getJson("/api/v1/loans/" + id, asha.authorization()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.schedule.length()").value(0));
    }

    @Test
    void parallelApprovalsAndPaymentsMoveMoneyOnce() throws Exception {
        Holder asha = holder("0");
        String id = read(apply(asha, "30000", 3, "50000").andReturn(), "$.id");
        Employee officer = newStaff("LOAN_OFFICER");
        Employee second = newStaff("LOAN_OFFICER");
        Callable<Integer> one = () -> approve(id, officer).andReturn().getResponse().getStatus();
        Callable<Integer> two = () -> approve(id, second).andReturn().getResponse().getStatus();
        assertThat(inParallel(java.util.List.of(one, two, one, two))).containsOnlyOnce(200).containsOnly(200, 409);
        assertThat(balance(asha)).isEqualByComparingTo("30000.00");

        Callable<Integer> payment = () -> pay(asha, id, 1).andReturn().getResponse().getStatus();
        assertThat(inParallel(Collections.nCopies(6, payment))).containsOnly(200);
        assertThat(balance(asha)).isEqualByComparingTo("19799.34");
    }

    @Test
    void quoteShowsTheCostWithoutSavingAnything() throws Exception {
        Holder asha = holder("0");
        postJson("/api/v1/loans/quote", asha.authorization(),
                "{\"type\":\"PERSONAL\",\"amount\":\"100000\",\"termMonths\":12}").andExpect(status().isOk())
                .andExpect(jsonPath("$.monthlyInstalment").value("8884.88"))
                .andExpect(jsonPath("$.annualRate").value("12.00"));
        getJson("/api/v1/loans", asha.authorization()).andExpect(jsonPath("$.length()").value(0));
    }

    private ResultActions apply(Holder holder, String amount, int months, String income) throws Exception {
        return postJson("/api/v1/loans", holder.authorization(), body(holder.accountId(), amount, months, income));
    }

    private static String body(String accountId, String amount, int months, String income) {
        return """
                {"type":"PERSONAL","amount":"%s","termMonths":%d,"monthlyIncome":"%s","accountId":"%s"}"""
                .formatted(amount, months, income, accountId);
    }

    private ResultActions approve(String id, Employee officer) throws Exception {
        return postJson("/api/v1/loans/" + id + "/approve", officer.authorization(), "");
    }

    private ResultActions pay(Holder holder, String id, int number) throws Exception {
        return postJson("/api/v1/loans/" + id + "/repayments/" + number + "/pay", holder.authorization(),
                "{\"fromAccountId\":\"" + holder.accountId() + "\"}");
    }
}
