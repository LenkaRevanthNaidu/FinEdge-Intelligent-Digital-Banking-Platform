package com.finedge.transaction.service;

import com.finedge.account.api.OwnAccounts;
import com.finedge.account.api.OwnAccounts.OwnAccount;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.domain.LedgerEntry;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository.AccountTotal;
import com.finedge.transaction.service.StatementService.StatementLine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Collects everything a printed statement shows. How it looks is decided by StatementPdf. */
@Service
public class AccountStatementService {

    /** Keeps one request from filling the server's memory. */
    static final int MAX_LINES = 5000;

    /** Lines are oldest first. opening + moneyIn - moneyOut is always closing. */
    public record AccountStatement(String holderName, String accountNumber, String accountType, LocalDate from,
                                   LocalDate to, BigDecimal opening, BigDecimal moneyIn, BigDecimal moneyOut,
                                   BigDecimal closing, List<StatementLine> lines, Instant createdAt) {
    }

    private final OwnAccounts accounts;
    private final CustomerDirectory customers;
    private final LedgerEntryRepository entries;
    private final StatementService statements;
    private final BankCalendar calendar;
    private final Clock clock;

    AccountStatementService(OwnAccounts accounts, CustomerDirectory customers, LedgerEntryRepository entries,
                            StatementService statements, BankCalendar calendar, Clock clock) {
        this.accounts = accounts;
        this.customers = customers;
        this.entries = entries;
        this.statements = statements;
        this.calendar = calendar;
        this.clock = clock;
    }

    /**
     * Both dates are included. REPEATABLE_READ: all queries see the same moment, so a transfer that
     * arrives between two of them cannot be in one number and missing in another.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AccountStatement create(UUID userId, UUID accountId, LocalDate from, LocalDate to) {
        checkPeriod(from, to);
        OwnAccount account = accounts.of(userId).stream().filter(own -> own.id().equals(accountId)).findFirst()
                .orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
        String holderName = customers.findByUserId(userId).map(CustomerSummary::fullName).orElseThrow();

        Instant start = statements.startOf(from);
        List<LedgerEntry> found = entries
                .findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderById(accountId, start,
                        statements.startOf(to.plusDays(1)), Limit.of(MAX_LINES + 1));
        if (found.size() > MAX_LINES) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TOO_MANY_TRANSACTIONS",
                    "There are more than " + MAX_LINES + " transactions. Choose a shorter period.");
        }
        BigDecimal opening = entries.findBalancesBefore(List.of(accountId), start).stream()
                .map(AccountTotal::balance).findFirst().orElse(BigDecimal.ZERO);
        BigDecimal moneyIn = sum(found, EntryDirection.CREDIT);
        BigDecimal moneyOut = sum(found, EntryDirection.DEBIT);
        BigDecimal closing = found.isEmpty() ? opening : found.getLast().getBalanceAfter();
        if (opening.add(moneyIn).subtract(moneyOut).compareTo(closing) != 0) {
            throw new IllegalStateException("The statement of account " + accountId + " does not add up");
        }
        return new AccountStatement(holderName, account.accountNumber(), account.type(), from, to, opening, moneyIn,
                moneyOut, closing, statements.toLines(accountId, found), clock.instant());
    }

    private void checkPeriod(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) {
            throw invalid("INVALID_DATE_RANGE", "The from date is after the to date.");
        }
        if (to.isAfter(calendar.realToday())) {
            throw invalid("DATE_IN_FUTURE", "A statement cannot end in the future.");
        }
        if (!to.isBefore(from.plusYears(1))) {
            throw invalid("PERIOD_TOO_LONG", "A statement covers at most one year.");
        }
    }

    private static ApiException invalid(String code, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static BigDecimal sum(List<LedgerEntry> entries, EntryDirection direction) {
        return entries.stream().filter(entry -> entry.getDirection() == direction).map(LedgerEntry::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
