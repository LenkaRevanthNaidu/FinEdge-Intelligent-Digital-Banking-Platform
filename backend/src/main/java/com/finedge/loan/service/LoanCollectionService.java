package com.finedge.loan.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.loan.api.LoanCollections;
import com.finedge.loan.api.LoanEvents;
import com.finedge.loan.api.LoanEvents.LoanInstalmentOverdue;
import com.finedge.loan.api.LoanEvents.LoanLateFeeCharged;
import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanApplicationRepository;
import com.finedge.loan.domain.LoanRepayment;
import com.finedge.transaction.api.LoanPostings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class LoanCollectionService implements LoanCollections {

    private final LoanApplicationRepository loans;
    private final CustomerDirectory customers;
    private final LoanPostings postings;
    private final LoanPayments payments;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final LoanProperties properties;

    LoanCollectionService(LoanApplicationRepository loans, CustomerDirectory customers, LoanPostings postings,
                          LoanPayments payments, AuditService audit, EventOutbox outbox, LoanProperties properties) {
        this.loans = loans;
        this.customers = customers;
        this.postings = postings;
        this.payments = payments;
        this.audit = audit;
        this.outbox = outbox;
        this.properties = properties;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> loansToCollect(LocalDate day) {
        return loans.findIdsWithUnpaidDueBy(day);
    }

    /** The lock on the loan makes a customer who pays by hand at this moment wait, and the other way round. */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Outcome collect(UUID loanId, LocalDate day) {
        LoanApplication loan = loans.lock(loanId).orElseThrow();
        UUID owner = customers.findById(loan.getCustomerId()).orElseThrow().userId();
        int collected = 0;
        int overdue = 0;
        BigDecimal amountCollected = BigDecimal.ZERO;
        BigDecimal lateFees = BigDecimal.ZERO;
        boolean moneyLeft = true;
        for (LoanRepayment instalment : loan.unpaidDueBy(day)) {
            // After one failure the later ones are not tried, because instalments are paid in order.
            Optional<UUID> paid = moneyLeft ? postings.collectIfPossible(
                    LoanPayments.toCollect(loan, instalment, owner), loan.getAccountId()) : Optional.empty();
            if (paid.isPresent()) {
                payments.record(owner, loan, instalment, paid.get(), true);
                collected++;
                amountCollected = amountCollected.add(instalment.amountDue());
                continue;
            }
            moneyLeft = false;
            if (!instalment.isLate()) {
                markOverdue(loan, instalment, owner);
                overdue++;
            }
            if (!instalment.hasLateFee() && !lastGraceDay(instalment).isAfter(day)) {
                lateFees = lateFees.add(chargeLateFee(loan, instalment, owner));
            }
        }
        return new Outcome(collected, amountCollected, overdue, lateFees);
    }

    private void markOverdue(LoanApplication loan, LoanRepayment instalment, UUID owner) {
        loan.markOverdue(instalment);
        audit.record(null, "LOAN_INSTALMENT_OVERDUE", "LOAN", loan.getId(),
                Map.of("instalment", instalment.getInstalmentNumber()));
        outbox.add(LoanEvents.TOPIC, loan.getId(), new LoanInstalmentOverdue(loan.getId(), owner,
                instalment.getInstalmentNumber(), instalment.getAmount(), instalment.getDueDate(),
                lastGraceDay(instalment)));
    }

    private BigDecimal chargeLateFee(LoanApplication loan, LoanRepayment instalment, UUID owner) {
        BigDecimal fee = instalment.getAmount().multiply(properties.lateFee().percent())
                .movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        if (fee.signum() == 0) {
            return fee;
        }
        loan.chargeLateFee(instalment, fee);
        audit.record(null, "LOAN_LATE_FEE_CHARGED", "LOAN", loan.getId(),
                Map.of("instalment", instalment.getInstalmentNumber(), "fee", fee.toPlainString()));
        outbox.add(LoanEvents.TOPIC, loan.getId(), new LoanLateFeeCharged(loan.getId(), owner,
                instalment.getInstalmentNumber(), fee, instalment.amountDue()));
        return fee;
    }

    private LocalDate lastGraceDay(LoanRepayment instalment) {
        return instalment.getDueDate().plusDays(properties.lateFee().graceDays());
    }
}
