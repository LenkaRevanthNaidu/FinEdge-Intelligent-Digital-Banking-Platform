package com.finedge.loan.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only, for showing. */
public interface OwnLoans {

    /** amount includes a late fee. type is a LoanType, such as HOME. */
    record NextInstalment(String type, LocalDate dueDate, BigDecimal amount, boolean late) {
    }

    /** The first unpaid instalment of each running loan, the earliest first. */
    List<NextInstalment> nextInstalments(UUID userId);
}
