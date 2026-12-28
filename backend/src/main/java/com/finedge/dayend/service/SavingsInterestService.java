package com.finedge.dayend.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.dayend.domain.InterestAccrual;
import com.finedge.dayend.domain.InterestAccrualRepository;
import com.finedge.transaction.api.InterestPostings;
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

/** Accrue means "earned but not paid yet". Interest is accrued every day and paid once a month. */
@Service
class SavingsInterestService {

    private final InterestAccrualRepository accruals;
    private final AccountDirectory accounts;
    private final CustomerDirectory customers;
    private final InterestPostings postings;
    private final BankCalendar calendar;
    private final DayEndProperties properties;

    SavingsInterestService(InterestAccrualRepository accruals, AccountDirectory accounts, CustomerDirectory customers,
                           InterestPostings postings, BankCalendar calendar, DayEndProperties properties) {
        this.accruals = accruals;
        this.accounts = accounts;
        this.customers = customers;
        this.postings = postings;
        this.calendar = calendar;
        this.properties = properties;
    }

    /** One transaction for all accounts, so a day has either all of its accruals or none. Returns their sum. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BigDecimal accrue(LocalDate day) {
        if (!accruals.existsByBusinessDate(day)) {
            List<UUID> ids = accounts.savingsAccounts().stream().map(AccountRef::id).toList();
            // The balance at the end of that day, not the balance now: the job may run hours or days later.
            Map<UUID, BigDecimal> balances = postings.balancesBefore(ids, calendar.endOf(day));
            accruals.saveAllAndFlush(balances.entrySet().stream()
                    .filter(account -> account.getValue().signum() > 0)
                    .map(account -> new InterestAccrual(account.getKey(), day, account.getValue(),
                            properties.savingsAnnualRate()))
                    .toList());
        }
        return accruals.sumOf(day);
    }

    /**
     * Pays everything that this account has earned so far and returns the amount. A frozen account gets nothing
     * now, but keeps its accruals for the next month end.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BigDecimal pay(AccountRef account, LocalDate upTo) {
        BigDecimal amount = accruals.sumUnpaid(account.id(), upTo).setScale(2, RoundingMode.HALF_UP);
        if (amount.signum() == 0) {
            return amount;
        }
        UUID owner = customers.findById(account.customerId()).orElseThrow().userId();
        Optional<UUID> transactionId = postings.pay(account.id(), owner, amount, upTo);
        transactionId.ifPresent(id -> accruals.markPaid(account.id(), upTo, id));
        return transactionId.isPresent() ? amount : BigDecimal.ZERO;
    }
}
