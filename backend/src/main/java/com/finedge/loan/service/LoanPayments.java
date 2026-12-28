package com.finedge.loan.service;

import com.finedge.common.audit.AuditService;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.loan.api.LoanEvents;
import com.finedge.loan.api.LoanEvents.LoanInstalmentPaid;
import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanRepayment;
import com.finedge.loan.domain.LoanStatus;
import com.finedge.transaction.api.LoanPostings.Instalment;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** What happens after the money of an instalment has moved, whichever way it was paid. */
@Component
class LoanPayments {

    private final AuditService audit;
    private final EventOutbox outbox;
    private final Clock clock;

    LoanPayments(AuditService audit, EventOutbox outbox, Clock clock) {
        this.audit = audit;
        this.outbox = outbox;
        this.clock = clock;
    }

    static Instalment toCollect(LoanApplication loan, LoanRepayment instalment, UUID ownerUserId) {
        return new Instalment(loan.getId(), instalment.getInstalmentNumber(), ownerUserId, instalment.getAmount(),
                instalment.getLateFee());
    }

    void record(UUID ownerUserId, LoanApplication loan, LoanRepayment instalment, UUID transactionId,
                boolean automatic) {
        int number = instalment.getInstalmentNumber();
        loan.recordPayment(instalment, transactionId, clock.instant());
        audit.record(automatic ? null : ownerUserId, "LOAN_INSTALMENT_PAID", "LOAN", loan.getId(),
                Map.of("instalment", number));
        outbox.add(LoanEvents.TOPIC, loan.getId(), new LoanInstalmentPaid(loan.getId(), ownerUserId, number,
                loan.getTermMonths(), instalment.getAmount(), loan.getStatus() == LoanStatus.CLOSED,
                instalment.getLateFee(), automatic));
    }
}
