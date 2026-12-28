package com.finedge.payment.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finedge.account.api.AccountDirectory;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.payment.domain.PaymentOrder;
import com.finedge.payment.domain.PaymentOrderRepository;
import com.finedge.payment.service.RazorpayClient.Payment;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Talks to Razorpay and then lets TopUpService change the database. There is no @Transactional here on
 * purpose: a database connection must not be held while we wait for another company's server.
 */
@Service
public class PaymentService {

    public record Settings(boolean enabled, BigDecimal minimumAmount, BigDecimal maximumAmount) {
    }

    /** What Razorpay's window needs. The key id is public. The key secret never leaves the backend. */
    public record Checkout(UUID paymentOrderId, String keyId, String razorpayOrderId, long amountInPaise,
                           String currency) {
    }

    /** Both events carry the captured payment. Whichever arrives second finds the order paid. */
    private static final Set<String> PAID_EVENTS = Set.of("payment.captured", "order.paid");

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final RazorpayClient razorpay;
    private final RazorpayProperties properties;
    private final TopUpService topUps;
    private final PaymentOrderRepository orders;
    private final CustomerDirectory customers;
    private final AccountDirectory accounts;
    private final ObjectMapper json;
    private final Clock clock;

    PaymentService(RazorpayClient razorpay, RazorpayProperties properties, TopUpService topUps,
                   PaymentOrderRepository orders, CustomerDirectory customers, AccountDirectory accounts,
                   ObjectMapper json, Clock clock) {
        this.razorpay = razorpay;
        this.properties = properties;
        this.topUps = topUps;
        this.orders = orders;
        this.customers = customers;
        this.accounts = accounts;
        this.json = json;
        this.clock = clock;
    }

    public Settings settings() {
        return new Settings(properties.enabled(), properties.minimumAmount(), properties.maximumAmount());
    }

    /** No Idempotency-Key here: a second order moves no money. Only a payment does, and each counts once. */
    public Checkout start(UUID userId, UUID accountId, BigDecimal amount) {
        requireEnabled();
        UUID customerId = customerId(userId);
        accounts.findOwnedBy(accountId, customerId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
        // Checked before the customer pays. If it is frozen in between, the order waits as PENDING.
        if (!accounts.isActive(accountId)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT_FROZEN",
                    "This account is frozen. Contact the bank.");
        }
        if (amount.compareTo(properties.minimumAmount()) < 0 || amount.compareTo(properties.maximumAmount()) > 0) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TOP_UP_AMOUNT_NOT_ALLOWED",
                    "You can add between " + properties.minimumAmount().toPlainString() + " and "
                            + properties.maximumAmount().toPlainString() + " at a time.");
        }
        UUID id = UUID.randomUUID();
        long paise = TopUpService.toPaise(amount);
        String razorpayOrderId = razorpay.createOrder(paise, id.toString());
        orders.save(new PaymentOrder(id, customerId, accountId, amount, razorpayOrderId, clock.instant()));
        return new Checkout(id, properties.keyId(), razorpayOrderId, paise, RazorpayClient.CURRENCY);
    }

    /**
     * The browser brings this proof after a payment. The signature covers our stored order id, so a proof
     * from another order does not fit. Then Razorpay is asked whether the money was really collected.
     */
    public PaymentOrder confirm(UUID userId, UUID orderId, String razorpayPaymentId, String signature) {
        requireEnabled();
        PaymentOrder order = own(userId, orderId);
        String signed = order.getRazorpayOrderId() + "|" + razorpayPaymentId;
        if (!RazorpaySignature.matches(signed.getBytes(StandardCharsets.UTF_8), properties.keySecret(), signature)) {
            log.warn("Wrong Razorpay signature for payment order {}", orderId);
            throw invalidSignature();
        }
        return settle(order);
    }

    /** For a customer who paid but closed the browser too early. It is safe without a proof: we ask Razorpay. */
    public PaymentOrder check(UUID userId, UUID orderId) {
        requireEnabled();
        return settle(own(userId, orderId));
    }

    public List<PaymentOrder> listOwn(UUID userId) {
        return orders.findTop10ByCustomerIdOrderByCreatedAtDesc(customerId(userId));
    }

    /** Anyone can call this address, so the signature over the exact bytes is the only proof of the sender. */
    public void receiveWebhook(byte[] body, String signature) {
        if (properties.webhookSecret().isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "WEBHOOK_OFF", "Webhooks are not set up.");
        }
        if (!RazorpaySignature.matches(body, properties.webhookSecret(), signature)) {
            throw invalidSignature();
        }
        try {
            JsonNode event = json.readTree(body);
            if (PAID_EVENTS.contains(event.path("event").asText())) {
                topUps.complete(json.treeToValue(event.at("/payload/payment/entity"), Payment.class));
            }
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK", "The webhook could not be read.");
        }
    }

    private PaymentOrder settle(PaymentOrder order) {
        if (order.isPaid()) {
            return order;
        }
        return collected(razorpay.paymentsOf(order.getRazorpayOrderId())).flatMap(topUps::complete).orElse(order);
    }

    /** Razorpay captures by itself in most accounts. Where it does not, an authorized payment is captured here. */
    private Optional<Payment> collected(List<Payment> attempts) {
        return withStatus(attempts, "captured").or(() -> withStatus(attempts, "authorized").map(razorpay::capture)
                .filter(payment -> payment.status().equals("captured")));
    }

    private static Optional<Payment> withStatus(List<Payment> attempts, String status) {
        return attempts.stream().filter(payment -> status.equals(payment.status())).findFirst();
    }

    private PaymentOrder own(UUID userId, UUID orderId) {
        return orders.findByIdAndCustomerId(orderId, customerId(userId)).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment not found."));
    }

    private UUID customerId(UUID userId) {
        return customers.findByUserId(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found.")).id();
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENTS_OFF",
                    "Adding money is not set up. Put Razorpay test keys in .env and restart the backend.");
        }
    }

    private static ApiException invalidSignature() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE", "The payment could not be verified.");
    }
}
