package com.finedge.loan.service;

import com.finedge.loan.api.OwnLoans;
import com.finedge.loan.domain.LoanRepayment;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class OwnLoansAdapter implements OwnLoans {

    private final LoanService loans;

    OwnLoansAdapter(LoanService loans) {
        this.loans = loans;
    }

    /** The transaction stays open so that Hibernate can load the instalments of each loan. */
    @Override
    @Transactional(readOnly = true)
    public List<NextInstalment> nextInstalments(UUID userId) {
        return loans.listOwn(userId).stream().flatMap(loan -> loan.getRepayments().stream()
                        .filter(line -> !line.isPaid())
                        .min(Comparator.comparing(LoanRepayment::getInstalmentNumber)).stream()
                        .map(line -> new NextInstalment(loan.getLoanType().name(), line.getDueDate(),
                                line.amountDue(), line.isLate())))
                .sorted(Comparator.comparing(NextInstalment::dueDate)).toList();
    }
}
