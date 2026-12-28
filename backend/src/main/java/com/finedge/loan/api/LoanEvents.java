package com.finedge.loan.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Kafka events of this module. Add fields if needed, but do not rename or remove any. */
public interface LoanEvents {

    String TOPIC = "finedge.loans";

    record LoanApproved(UUID loanId, UUID customerUserId, BigDecimal amount, BigDecimal monthlyInstalment,
                        int termMonths) {
    }

    record LoanRejected(UUID loanId, UUID customerUserId, BigDecimal amount, String reason) {
    }

    record LoanInstalmentPaid(UUID loanId, UUID customerUserId, int instalmentNumber, int termMonths,
                              BigDecimal amount, boolean loanClosed, BigDecimal lateFee, boolean automatic) {
    }

    record LoanInstalmentOverdue(UUID loanId, UUID customerUserId, int instalmentNumber, BigDecimal amount,
                                 LocalDate dueDate, LocalDate lastDayWithoutFee) {
    }

    record LoanLateFeeCharged(UUID loanId, UUID customerUserId, int instalmentNumber, BigDecimal lateFee,
                              BigDecimal amountDue) {
    }
}
