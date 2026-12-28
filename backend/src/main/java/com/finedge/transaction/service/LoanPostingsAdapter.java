package com.finedge.transaction.service;

import com.finedge.account.api.AccountPostings;
import com.finedge.transaction.api.LoanPostings;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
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
        postings.lock(List.of(AccountPostings.LOAN_ACCOUNT_ID, toAccountId));
        return ledger.post(new Movement(TransactionType.LOAN_DISBURSEMENT, officerId, "loan:" + loanId,
                AccountPostings.LOAN_ACCOUNT_ID, toAccountId, amount, "Loan paid out")).transactionId();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID collect(Instalment instalment, UUID fromAccountId) {
        lockFor(fromAccountId);
        return postInstalment(instalment, fromAccountId);
    }

    /** Asks first. An exception from debit would mark the caller's whole transaction for rollback. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> collectIfPossible(Instalment instalment, UUID fromAccountId) {
        lockFor(fromAccountId);
        return postings.canDebit(fromAccountId, instalment.total())
                ? Optional.of(postInstalment(instalment, fromAccountId)) : Optional.empty();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID collectOnline(Instalment instalment) {
        return collect(instalment, AccountPostings.RAZORPAY_ACCOUNT_ID);
    }

    private void lockFor(UUID fromAccountId) {
        postings.lock(List.of(fromAccountId, AccountPostings.LOAN_ACCOUNT_ID, AccountPostings.FEE_ACCOUNT_ID));
    }

    /** The key does not say how it was paid, so an instalment can be collected only once in total. */
    private UUID postInstalment(Instalment instalment, UUID fromAccountId) {
        String key = "loan:" + instalment.loanId() + ":" + instalment.number();
        UUID transactionId = ledger.post(new Movement(TransactionType.LOAN_REPAYMENT, instalment.customerUserId(), key,
                fromAccountId, AccountPostings.LOAN_ACCOUNT_ID, instalment.amount(),
                "Loan instalment " + instalment.number())).transactionId();
        if (instalment.lateFee().signum() > 0) {
            ledger.post(new Movement(TransactionType.LATE_FEE, instalment.customerUserId(), key + ":fee",
                    fromAccountId, AccountPostings.FEE_ACCOUNT_ID, instalment.lateFee(),
                    "Late fee for loan instalment " + instalment.number()));
        }
        return transactionId;
    }
}
