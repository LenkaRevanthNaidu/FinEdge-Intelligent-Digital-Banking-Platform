package com.finedge.transaction.service;

import com.finedge.account.api.AccountPostings;
import com.finedge.transaction.api.LoanPostings;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Keys contain a colon, which clients cannot use, so they never clash with a customer's own key. */
@Service
class LoanPostingsAdapter implements LoanPostings {

    private final LedgerService ledger;
    private final AccountPostings postings;

    LoanPostingsAdapter(LedgerService ledger, AccountPostings postings) {
        this.ledger = ledger;
        this.postings = postings;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID payOut(UUID loanId, UUID officerId, UUID toAccountId, BigDecimal amount) {
        return post(new Movement(TransactionType.LOAN_DISBURSEMENT, officerId, "loan:" + loanId,
                AccountPostings.LOAN_ACCOUNT_ID, toAccountId, amount, "Loan paid out"));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID collect(UUID loanId, int instalmentNumber, UUID customerUserId, UUID fromAccountId,
                        BigDecimal amount) {
        return post(new Movement(TransactionType.LOAN_REPAYMENT, customerUserId,
                "loan:" + loanId + ":" + instalmentNumber, fromAccountId, AccountPostings.LOAN_ACCOUNT_ID, amount,
                "Loan instalment " + instalmentNumber));
    }

    /** The same key as above: an instalment can be collected once, whichever way it is paid. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID collectOnline(UUID loanId, int instalmentNumber, UUID customerUserId, BigDecimal amount) {
        return collect(loanId, instalmentNumber, customerUserId, AccountPostings.RAZORPAY_ACCOUNT_ID, amount);
    }

    private UUID post(Movement movement) {
        postings.lock(List.of(movement.fromAccountId(), movement.toAccountId()));
        return ledger.post(movement).transactionId();
    }
}
