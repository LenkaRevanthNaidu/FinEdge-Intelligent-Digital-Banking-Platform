package com.finedge.dayend.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.common.audit.AuditService;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.common.error.ApiException;
import com.finedge.dayend.domain.BankDay;
import com.finedge.dayend.domain.BankDay.Totals;
import com.finedge.dayend.domain.BankDayRepository;
import com.finedge.loan.api.LoanCollections;
import com.finedge.loan.api.LoanCollections.Outcome;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Closes bank days, one after the other and without gaps. Every account and every loan is its own transaction,
 * so one problem does not undo the work for everybody else.
 */
@Service
public class DayEndService {

    /** nextDay is the first day that is not closed yet. */
    public record Status(LocalDate nextDay, LocalDate realToday, boolean simulationEnabled, int maxDaysPerRequest,
                         BigDecimal savingsAnnualRate, List<BankDay> closedDays) {
    }

    private static final Logger log = LoggerFactory.getLogger(DayEndService.class);

    private final BankDayRepository days;
    private final BankCalendar calendar;
    private final SavingsInterestService interest;
    private final LoanCollections loans;
    private final AccountDirectory accounts;
    private final AuditService audit;
    private final DayEndProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    DayEndService(BankDayRepository days, BankCalendar calendar, SavingsInterestService interest,
                  LoanCollections loans, AccountDirectory accounts, AuditService audit, DayEndProperties properties,
                  TransactionTemplate transaction, Clock clock) {
        this.days = days;
        this.calendar = calendar;
        this.interest = interest;
        this.loans = loans;
        this.accounts = accounts;
        this.audit = audit;
        this.properties = properties;
        this.transaction = transaction;
        this.clock = clock;
    }

    public Status status() {
        return new Status(nextDay(), calendar.realToday(), properties.simulationEnabled(),
                properties.maxDaysPerRequest(), properties.savingsAnnualRate(),
                days.findTop100ByOrderByBusinessDateDesc());
    }

    /** For the scheduler: every day that is really over, also those on which the application was off. */
    public void closeFinishedDays() {
        closeAll(null, calendar.realToday().minusDays(1));
    }

    /**
     * For an administrator, who may also close days in the future. The request names the last day instead of a
     * number of days, so sending it twice closes nothing twice.
     */
    public Status closeThrough(UUID adminId, LocalDate lastDay) {
        if (!lastDay.isBefore(calendar.realToday()) && !properties.simulationEnabled()) {
            throw rule("DAY_NOT_OVER", "Only days that are over can be closed.");
        }
        if (lastDay.isAfter(nextDay().plusDays(properties.maxDaysPerRequest() - 1L))) {
            throw rule("TOO_MANY_DAYS", "Close at most " + properties.maxDaysPerRequest() + " days at a time.");
        }
        closeAll(adminId, lastDay);
        return status();
    }

    private void closeAll(UUID closedBy, LocalDate lastDay) {
        for (LocalDate day = nextDay(); !day.isAfter(lastDay); day = day.plusDays(1)) {
            close(closedBy, day);
        }
    }

    /** This transaction only holds the lock and writes the result. The steps commit by themselves. */
    private void close(UUID closedBy, LocalDate day) {
        transaction.executeWithoutResult(status -> {
            days.waitForTurn();
            if (days.existsById(day)) {
                return;   // another run closed it while this one waited
            }
            Totals totals = work(day);
            days.save(new BankDay(day, clock.instant(), closedBy, totals));
            audit.record(closedBy, "BANK_DAY_CLOSED", "BANK_DAY", day, Map.of("failures", totals.failures()));
            log.info("Closed bank day {}: {}", day, totals);
        });
    }

    /** Every step may run again after a crash: accruals, payments and fees each exist once per day or instalment. */
    private Totals work(LocalDate day) {
        BigDecimal accrued = interest.accrue(day);
        BigDecimal paid = BigDecimal.ZERO;
        int failures = 0;
        boolean monthEnd = day.plusDays(1).getDayOfMonth() == 1;
        for (AccountRef account : monthEnd ? accounts.savingsAccounts() : List.<AccountRef>of()) {
            try {
                paid = paid.add(interest.pay(account, day));
            } catch (RuntimeException ex) {
                failures++;
                log.error("No interest for account {} on {}. Its accruals wait for the next month end.",
                        account.id(), day, ex);
            }
        }

        int collected = 0;
        int overdue = 0;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal fees = BigDecimal.ZERO;
        // After the interest, which may be just what an account needs for its instalment.
        for (UUID loanId : loans.loansToCollect(day)) {
            try {
                Outcome outcome = loans.collect(loanId, day);
                collected += outcome.collected();
                overdue += outcome.overdue();
                amount = amount.add(outcome.amountCollected());
                fees = fees.add(outcome.lateFees());
            } catch (RuntimeException ex) {
                failures++;
                log.error("Loan {} failed on {}. The next day tries it again.", loanId, day, ex);
            }
        }
        return new Totals(accrued, paid, collected, amount, overdue, fees, failures);
    }

    /** A bank without any closed day starts with yesterday. */
    private LocalDate nextDay() {
        return calendar.lastClosedDay().map(day -> day.plusDays(1)).orElseGet(() -> calendar.realToday().minusDays(1));
    }

    private static ApiException rule(String code, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
