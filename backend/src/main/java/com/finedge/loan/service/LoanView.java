package com.finedge.loan.service;

import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanRepayment;
import com.finedge.loan.domain.LoanStatus;
import com.finedge.loan.domain.LoanType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** One loan with its full schedule. Built inside the transaction, because the schedule loads lazily. */
public record LoanView(UUID id, UUID customerId, String customerName, UUID accountId, LoanType type,
                       LoanStatus status, BigDecimal amount, int termMonths, BigDecimal annualRate,
                       BigDecimal monthlyInstalment, BigDecimal monthlyIncome, BigDecimal outstandingPrincipal,
                       Instant submittedAt, Instant decidedAt, String rejectionReason, List<Line> schedule) {

    public record Line(int number, LocalDate dueDate, BigDecimal principal, BigDecimal interest, BigDecimal amount,
                       BigDecimal balanceAfter, Instant paidAt, boolean overdue, BigDecimal lateFee,
                       BigDecimal amountDue) {
    }

    static LoanView from(LoanApplication loan, String customerName) {
        return new LoanView(loan.getId(), loan.getCustomerId(), customerName, loan.getAccountId(),
                loan.getLoanType(), loan.getStatus(), loan.getAmount(), loan.getTermMonths(), loan.getAnnualRate(),
                loan.getMonthlyInstalment(), loan.getMonthlyIncome(), loan.outstandingPrincipal(),
                loan.getSubmittedAt(), loan.getDecidedAt(), loan.getRejectionReason(),
                loan.getRepayments().stream().map(LoanView::line).toList());
    }

    private static Line line(LoanRepayment line) {
        return new Line(line.getInstalmentNumber(), line.getDueDate(), line.getPrincipal(), line.getInterest(),
                line.getAmount(), line.getBalanceAfter(), line.getPaidAt(),
                line.isLate() && !line.isPaid(), line.getLateFee(), line.amountDue());
    }
}
