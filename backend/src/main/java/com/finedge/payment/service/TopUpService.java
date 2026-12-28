package com.finedge.payment.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.payment.domain.PaymentOrder;
import com.finedge.payment.domain.PaymentOrderRepository;
import com.finedge.transaction.api.TopUpPostings;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The database half of a top-up. It never calls Razorpay, so its transactions stay short. */
@Service
class TopUpService {

    private final PaymentOrderRepository orders;
    private final CustomerDirectory customers;
    private final TopUpPostings postings;
    private final AuditService audit;
    private final Clock clock;

    TopUpService(PaymentOrderRepository orders, CustomerDirectory customers, TopUpPostings postings,
                 AuditService audit, Clock clock) {
        this.orders = orders;
        this.customers = customers;
        this.postings = postings;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Adds the money once, however often and from wherever the same payment is reported. Empty when the
     * order is not ours. The payment must come from Razorpay itself, never from the browser.
     */
    @Transactional
    public Optional<PaymentOrder> complete(RazorpayClient.Payment payment) {
        Optional<PaymentOrder> found = orders.lockByRazorpayOrderId(payment.orderId());
        if (found.isEmpty() || found.get().isPaid()) {
            return found;
        }
        PaymentOrder order = found.get();
        if (payment.amount() != toPaise(order.getAmount()) || !RazorpayClient.CURRENCY.equals(payment.currency())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_AMOUNT_MISMATCH",
                    "The paid amount is not the ordered amount, so no money was added.");
        }
        UUID userId = customers.findById(order.getCustomerId()).orElseThrow().userId();
        UUID transactionId = postings.receive(order.getId(), userId, order.getAccountId(), order.getAmount());
        order.markPaid(payment.id(), transactionId, clock.instant());
        audit.record(userId, "TOP_UP_COMPLETED", "PAYMENT_ORDER", order.getId(), Map.of());
        return found;
    }

    /** 1500.50 becomes 150050. "Exact" means "fail rather than round". */
    static long toPaise(BigDecimal rupees) {
        return rupees.movePointRight(2).longValueExact();
    }
}
