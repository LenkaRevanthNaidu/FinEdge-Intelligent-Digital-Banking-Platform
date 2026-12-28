package com.finedge.payment.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.loan.api.LoanInstalments;
import com.finedge.payment.domain.PaymentOrder;
import com.finedge.payment.domain.PaymentOrderRepository;
import com.finedge.payment.domain.PaymentOutcome;
import com.finedge.transaction.api.TopUpPostings;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The database half of a payment. It never calls Razorpay, so its transactions stay short. */
@Service
class SettlementService {

    private final PaymentOrderRepository orders;
    private final CustomerDirectory customers;
    private final TopUpPostings postings;
    private final LoanInstalments instalments;
    private final AuditService audit;
    private final Clock clock;

    SettlementService(PaymentOrderRepository orders, CustomerDirectory customers, TopUpPostings postings,
                      LoanInstalments instalments, AuditService audit, Clock clock) {
        this.orders = orders;
        this.customers = customers;
        this.postings = postings;
        this.instalments = instalments;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Uses the money once, however often and from wherever the same payment is reported. Empty when the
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
                    "The paid amount is not the ordered amount, so it was not used.");
        }
        UUID userId = customers.findById(order.getCustomerId()).orElseThrow().userId();
        Optional<UUID> instalmentPaid = order.isForInstalment()
                ? instalments.payOnline(userId, order.getLoanId(), order.getInstalmentNumber(),
                        order.getAmount()) : Optional.empty();
        if (instalmentPaid.isPresent()) {
            order.markPaid(payment.id(), instalmentPaid.get(), PaymentOutcome.INSTALMENT_PAID, clock.instant());
        } else {
            // Adding money, or an instalment that was paid from an account, or got a late fee, while Razorpay's
            // window was open.
            // The customer has paid Razorpay, so the money must not disappear: it goes to their account.
            UUID transactionId = postings.receive(order.getId(), userId, order.getAccountId(), order.getAmount());
            order.markPaid(payment.id(), transactionId, PaymentOutcome.ACCOUNT_CREDITED, clock.instant());
            audit.record(userId, "TOP_UP_COMPLETED", "PAYMENT_ORDER", order.getId(), Map.of());
        }
        return found;
    }

    /** 1500.50 becomes 150050. "Exact" means "fail rather than round". */
    static long toPaise(BigDecimal rupees) {
        return rupees.movePointRight(2).longValueExact();
    }
}
