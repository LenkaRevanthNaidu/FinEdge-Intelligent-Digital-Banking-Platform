package com.finedge.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.finedge.FakeRazorpay;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** The instalment of every loan here is 10,200.66. */
class LoanPaymentIT extends BankingIT {

    private record Order(String id, String razorpayId) {
    }

    @Test
    void razorpayPaysTheInstalmentAndLeavesTheAccountAlone() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        Order order = start(asha, loan, 1);
        String payment = RAZORPAY.pay(order.razorpayId(), "captured");

        confirm(asha, order, payment).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.outcome").value("INSTALMENT_PAID"))
                .andExpect(jsonPath("$.instalmentNumber").value(1));
        confirm(asha, order, payment).andExpect(status().isOk());

        assertThat(balance(asha)).isEqualByComparingTo("30000.00");
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.schedule[0].paidAt").isNotEmpty())
                .andExpect(jsonPath("$.schedule[1].paidAt").isEmpty());
        post(asha, loan, 1).andExpect(status().isConflict());
        booksBalance();
    }

    @Test
    void lastInstalmentClosesTheLoan() throws Exception {
        Holder asha = holder("5000.00");
        String loan = loan(asha);
        payFromAccount(asha, loan, 1);
        payFromAccount(asha, loan, 2);
        Order order = start(asha, loan, 3);
        RAZORPAY.pay(order.razorpayId(), "captured");
        check(asha, order).andExpect(jsonPath("$.outcome").value("INSTALMENT_PAID"));
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.status").value("CLOSED"));
    }

    @Test
    void moneyForAnInstalmentThatWasPaidMeanwhileGoesToTheAccount() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        Order order = start(asha, loan, 1);
        payFromAccount(asha, loan, 1);
        assertThat(balance(asha)).isEqualByComparingTo("19799.34");

        RAZORPAY.pay(order.razorpayId(), "captured");
        check(asha, order).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.outcome").value("ACCOUNT_CREDITED"));
        assertThat(balance(asha)).isEqualByComparingTo("30000.00");
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.schedule[1].paidAt").isEmpty());
        booksBalance();
    }

    @Test
    void unfinishedOrderIsUsedAgainAndALatePaymentIsFound() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        Order first = start(asha, loan, 1);
        assertThat(start(asha, loan, 1)).isEqualTo(first);

        RAZORPAY.pay(first.razorpayId(), "captured");   // paid, but the browser was closed
        post(asha, loan, 1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSTALMENT_ALREADY_PAID"));
        getJson("/api/v1/payments/orders", asha.authorization()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].outcome").value("INSTALMENT_PAID"));
    }

    @Test
    void clicksAtTheSameMomentShareOneOrder() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        List<Callable<Integer>> clicks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            clicks.add(() -> post(asha, loan, 1).andReturn().getResponse().getStatus());
        }
        assertThat(inParallel(clicks)).containsOnly(201);
        getJson("/api/v1/payments/orders", asha.authorization()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void bothWaysAtTheSameMomentPayTheInstalmentOnce() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        Order order = start(asha, loan, 1);
        RAZORPAY.pay(order.razorpayId(), "captured");
        assertThat(inParallel(List.of(
                () -> check(asha, order).andReturn().getResponse().getStatus(),
                () -> payRequest(asha, loan, 1).andReturn().getResponse().getStatus()))).containsOnly(200);
        // Razorpay first: the account pays nothing. Account first: it pays and then receives Razorpay's money.
        assertThat(balance(asha)).isEqualByComparingTo("30000.00");
        booksBalance();
    }

    @Test
    void onlyTheOwnerPaysAndInOrder() throws Exception {
        Holder asha = holder("0");
        Holder ravi = holder("0");
        String loan = loan(asha);
        post(ravi, loan, 1).andExpect(status().isNotFound());
        post(asha, loan, 2).andExpect(jsonPath("$.code").value("EARLIER_INSTALMENT_UNPAID"));
        post(asha, loan, 4).andExpect(status().isNotFound());
        post(asha, loan, 0).andExpect(status().isBadRequest());
    }

    private String loan(Holder holder) throws Exception {
        String id = read(postJson("/api/v1/loans", holder.authorization(), """
                {"type":"PERSONAL","amount":"30000","termMonths":3,"monthlyIncome":"50000","accountId":"%s"}"""
                .formatted(holder.accountId())).andExpect(status().isCreated()).andReturn(), "$.id");
        postJson("/api/v1/loans/" + id + "/approve", newStaff("LOAN_OFFICER").authorization(), "")
                .andExpect(status().isOk());
        return id;
    }

    private ResultActions post(Holder holder, String loan, int number) throws Exception {
        return postJson("/api/v1/payments/loan-instalments", holder.authorization(),
                "{\"loanId\":\"%s\",\"instalmentNumber\":%d}".formatted(loan, number));
    }

    private Order start(Holder holder, String loan, int number) throws Exception {
        MvcResult result = post(holder, loan, number).andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountInPaise").value(number == 3 ? 1020067 : 1020066)).andReturn();
        return new Order(read(result, "$.paymentOrderId"), read(result, "$.razorpayOrderId"));
    }

    private ResultActions confirm(Holder holder, Order order, String payment) throws Exception {
        return postJson("/api/v1/payments/orders/" + order.id() + "/confirm", holder.authorization(),
                "{\"razorpayPaymentId\":\"%s\",\"razorpaySignature\":\"%s\"}".formatted(payment,
                        FakeRazorpay.sign(order.razorpayId() + "|" + payment, FakeRazorpay.KEY_SECRET)));
    }

    private ResultActions check(Holder holder, Order order) throws Exception {
        return postJson("/api/v1/payments/orders/" + order.id() + "/check", holder.authorization(), "{}");
    }

    private ResultActions payRequest(Holder holder, String loan, int number) throws Exception {
        return postJson("/api/v1/loans/" + loan + "/repayments/" + number + "/pay", holder.authorization(),
                "{\"fromAccountId\":\"" + holder.accountId() + "\"}");
    }

    private void payFromAccount(Holder holder, String loan, int number) throws Exception {
        payRequest(holder, loan, number).andExpect(status().isOk());
    }

    private void booksBalance() throws Exception {
        getJson("/api/v1/reports/reconciliation", admin()).andExpect(jsonPath("$.balanced").value(true));
    }
}
