package com.finedge.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import com.finedge.FakeRazorpay;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

class PaymentIT extends BankingIT {

    private record Order(String id, String razorpayId) {
    }

    @AfterEach
    void razorpayWorksAgain() {
        RAZORPAY.down = false;
    }

    @Test
    void verifiedPaymentAddsTheMoneyOnce() throws Exception {
        Holder asha = holder("100.00");
        Order order = start(asha, "1500.50");
        getJson("/api/v1/payments/orders", asha.authorization()).andExpect(jsonPath("$[0].status").value("PENDING"));
        assertThat(balance(asha)).isEqualByComparingTo("100.00");

        String payment = RAZORPAY.pay(order.razorpayId(), "captured");
        confirm(asha, order, payment).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.transactionId").isNotEmpty());
        confirm(asha, order, payment).andExpect(status().isOk());
        check(asha, order).andExpect(status().isOk());
        webhook(RAZORPAY.webhook("order.paid", payment)).andExpect(status().isNoContent());
        assertThat(balance(asha)).isEqualByComparingTo("1600.50");

        getJson("/api/v1/accounts/" + asha.accountId() + "/transactions", asha.authorization())
                .andExpect(jsonPath("$.items[0].type").value("TOP_UP"))
                .andExpect(jsonPath("$.items[0].counterparty").value("INTERNAL-RAZORPAY"));
        getJson("/api/v1/reports/reconciliation", admin()).andExpect(jsonPath("$.balanced").value(true));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Money added"))));
    }

    @Test
    void forgedOrBorrowedProofAddsNothing() throws Exception {
        Holder asha = holder("0");
        Order small = start(asha, "1.00");
        Order large = start(asha, "50000.00");
        String payment = RAZORPAY.pay(small.razorpayId(), "captured");
        String signature = FakeRazorpay.sign(small.razorpayId() + "|" + payment, FakeRazorpay.KEY_SECRET);

        confirm(asha, large, payment, signature).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));
        confirm(asha, small, payment, "0".repeat(64)).andExpect(status().isBadRequest());
        assertThat(balance(asha)).isEqualByComparingTo("0");
    }

    @Test
    void unpaidOrFailedOrderStaysPending() throws Exception {
        Holder asha = holder("0");
        Order order = start(asha, "10.00");
        check(asha, order).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        RAZORPAY.pay(order.razorpayId(), "failed");
        check(asha, order).andExpect(jsonPath("$.status").value("PENDING"));

        String reserved = RAZORPAY.pay(order.razorpayId(), "authorized");
        check(asha, order).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(RAZORPAY.statusOf(reserved)).isEqualTo("captured");
        assertThat(balance(asha)).isEqualByComparingTo("10.00");
    }

    @Test
    void differentPaidAmountIsRefused() throws Exception {
        Holder asha = holder("0");
        Order order = start(asha, "500.00");
        RAZORPAY.pay(order.razorpayId(), "captured", 100);
        check(asha, order).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("PAYMENT_AMOUNT_MISMATCH"));
        assertThat(balance(asha)).isEqualByComparingTo("0");
    }

    @Test
    void webhookNeedsRazorpaysSignature() throws Exception {
        Holder asha = holder("0");
        Order order = start(asha, "20.00");
        String body = RAZORPAY.webhook("payment.captured", RAZORPAY.pay(order.razorpayId(), "captured"));

        webhook(body, null).andExpect(status().isBadRequest());
        webhook(body, FakeRazorpay.sign(body + " ", FakeRazorpay.WEBHOOK_SECRET)).andExpect(status().isBadRequest());
        assertThat(balance(asha)).isEqualByComparingTo("0");
        webhook(body).andExpect(status().isNoContent());
        assertThat(balance(asha)).isEqualByComparingTo("20.00");

        // Signed, but about an order that FinEdge never made: accepted and ignored.
        webhook(RAZORPAY.webhook("payment.captured", RAZORPAY.pay("order_unknown", "captured", 100)))
                .andExpect(status().isNoContent());
        webhook("{\"event\":\"payment.failed\"}").andExpect(status().isNoContent());
    }

    @Test
    void browserAndWebhookAtTheSameMomentAddTheMoneyOnce() throws Exception {
        Holder asha = holder("0");
        Order order = start(asha, "300.00");
        String payment = RAZORPAY.pay(order.razorpayId(), "captured");
        List<Callable<Integer>> reports = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            reports.add(() -> confirm(asha, order, payment).andReturn().getResponse().getStatus());
            reports.add(() -> webhook(RAZORPAY.webhook("payment.captured", payment)).andReturn().getResponse()
                    .getStatus());
        }
        assertThat(inParallel(reports)).containsOnly(200, 204);
        assertThat(balance(asha)).isEqualByComparingTo("300.00");
    }

    @Test
    void frozenAccountGetsTheMoneyAfterUnfreezing() throws Exception {
        Holder asha = holder("0");
        Order order = start(asha, "40.00");
        RAZORPAY.pay(order.razorpayId(), "captured");
        setAccountStatus(asha, "FROZEN").andExpect(status().isOk());
        postOrder(asha, "40.00").andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        check(asha, order).andExpect(status().isUnprocessableEntity());
        setAccountStatus(asha, "ACTIVE").andExpect(status().isOk());
        check(asha, order).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(balance(asha)).isEqualByComparingTo("40.00");
    }

    @Test
    void customersReachOnlyTheirOwnPaymentsAndAccounts() throws Exception {
        Holder asha = holder("0");
        Holder ravi = holder("0");
        Order order = start(asha, "10.00");
        check(ravi, order).andExpect(status().isNotFound());
        confirm(ravi, order, RAZORPAY.pay(order.razorpayId(), "captured")).andExpect(status().isNotFound());
        postJson("/api/v1/payments/orders", ravi.authorization(),
                "{\"accountId\":\"" + asha.accountId() + "\",\"amount\":\"10.00\"}").andExpect(status().isNotFound());
        getJson("/api/v1/payments/orders", ravi.authorization()).andExpect(jsonPath("$.length()").value(0));
        getJson("/api/v1/payments/orders", asha.employee().authorization()).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/payments/orders/" + UUID.randomUUID() + "/check"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void amountLimitsAndOutagesAreReported() throws Exception {
        Holder asha = holder("0");
        postOrder(asha, "0.99").andExpect(status().isUnprocessableEntity());
        postOrder(asha, "100000.01").andExpect(jsonPath("$.code").value("TOP_UP_AMOUNT_NOT_ALLOWED"));
        postOrder(asha, "10.001").andExpect(status().isBadRequest());

        Order order = start(asha, "10.00");
        String payment = RAZORPAY.pay(order.razorpayId(), "captured");
        RAZORPAY.down = true;
        postOrder(asha, "10.00").andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("PAYMENT_PROVIDER_UNAVAILABLE"));
        confirm(asha, order, payment).andExpect(status().isBadGateway());
        RAZORPAY.down = false;
        confirm(asha, order, payment).andExpect(jsonPath("$.status").value("PAID"));
    }

    private ResultActions postOrder(Holder holder, String amount) throws Exception {
        return postJson("/api/v1/payments/orders", holder.authorization(),
                "{\"accountId\":\"%s\",\"amount\":\"%s\"}".formatted(holder.accountId(), amount));
    }

    private Order start(Holder holder, String amount) throws Exception {
        MvcResult result = postOrder(holder, amount).andExpect(status().isCreated())
                .andExpect(jsonPath("$.keyId").value(FakeRazorpay.KEY_ID)).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(FakeRazorpay.KEY_SECRET);
        return new Order(read(result, "$.paymentOrderId"), read(result, "$.razorpayOrderId"));
    }

    private ResultActions confirm(Holder holder, Order order, String payment) throws Exception {
        return confirm(holder, order, payment,
                FakeRazorpay.sign(order.razorpayId() + "|" + payment, FakeRazorpay.KEY_SECRET));
    }

    private ResultActions confirm(Holder holder, Order order, String payment, String signature) throws Exception {
        return postJson("/api/v1/payments/orders/" + order.id() + "/confirm", holder.authorization(),
                "{\"razorpayPaymentId\":\"%s\",\"razorpaySignature\":\"%s\"}".formatted(payment, signature));
    }

    private ResultActions check(Holder holder, Order order) throws Exception {
        return postJson("/api/v1/payments/orders/" + order.id() + "/check", holder.authorization(), "{}");
    }

    private ResultActions webhook(String body) throws Exception {
        return webhook(body, FakeRazorpay.sign(body, FakeRazorpay.WEBHOOK_SECRET));
    }

    private ResultActions webhook(String body, String signature) throws Exception {
        var request = post("/api/v1/payments/razorpay/webhook").contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(signature == null ? request : request.header("X-Razorpay-Signature", signature));
    }
}
