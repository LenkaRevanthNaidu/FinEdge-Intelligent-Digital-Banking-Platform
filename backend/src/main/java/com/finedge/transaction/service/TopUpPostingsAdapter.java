package com.finedge.transaction.service;

import com.finedge.account.api.AccountPostings;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.transaction.api.TopUpPostings;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.TopUpCompleted;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The key contains a colon, which clients cannot use, so it never clashes with a customer's own key. */
@Service
class TopUpPostingsAdapter implements TopUpPostings {

    private final LedgerService ledger;
    private final AccountPostings postings;
    private final EventOutbox outbox;

    TopUpPostingsAdapter(LedgerService ledger, AccountPostings postings, EventOutbox outbox) {
        this.ledger = ledger;
        this.postings = postings;
        this.outbox = outbox;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID receive(UUID paymentOrderId, UUID customerUserId, UUID toAccountId, BigDecimal amount) {
        postings.lock(List.of(AccountPostings.RAZORPAY_ACCOUNT_ID, toAccountId));
        TransactionReceipt receipt = ledger.post(new Movement(TransactionType.TOP_UP, customerUserId,
                "topup:" + paymentOrderId, AccountPostings.RAZORPAY_ACCOUNT_ID, toAccountId, amount,
                "Added with Razorpay (test mode)"));
        outbox.add(TransactionEvents.TOPIC, toAccountId, new TopUpCompleted(receipt.transactionId(), customerUserId,
                receipt.toAccountNumber(), receipt.amount()));
        return receipt.transactionId();
    }
}
