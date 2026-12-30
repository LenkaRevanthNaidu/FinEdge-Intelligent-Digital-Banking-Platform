package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.common.error.ApiException;
import com.finedge.transaction.domain.BankTransaction;
import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.domain.LedgerEntry;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository.ReturnedTotal;
import com.finedge.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StatementService {

    /** counterparty is the account number on the other side. returnedAmount is null unless a transfer was reversed. */
    public record StatementLine(UUID transactionId, TransactionType type, EntryDirection direction,
                                BigDecimal amount, BigDecimal balanceAfter, String counterparty,
                                String description, Instant createdAt, BigDecimal returnedAmount) {
    }

    private final LedgerEntryRepository entries;
    private final AccountDirectory accounts;
    private final TransactionProperties properties;

    StatementService(LedgerEntryRepository entries, AccountDirectory accounts, TransactionProperties properties) {
        this.entries = entries;
        this.accounts = accounts;
        this.properties = properties;
    }

    /** Both dates are whole days in the bank's time zone, and both are included. Null means no limit. */
    @Transactional(readOnly = true)
    public Page<StatementLine> history(UUID userId, UUID accountId, LocalDate from, LocalDate to, int page,
                                       int size) {
        accounts.findVisibleTo(accountId, userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found."));
        if (from != null && to != null && from.isAfter(to)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE", "The from date is after the to date.");
        }
        Instant start = from == null ? Instant.EPOCH : startOf(from);
        Instant end = to == null ? startOf(LocalDate.of(9999, 1, 1)) : startOf(to.plusDays(1));
        Page<LedgerEntry> found = entries
                .findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdDesc(accountId, start, end,
                        PageRequest.of(page, size));
        return new PageImpl<>(toLines(accountId, found.getContent()), found.getPageable(), found.getTotalElements());
    }

    /** What a customer reads instead of bare ledger entries. All entries must belong to this account. */
    List<StatementLine> toLines(UUID accountId, List<LedgerEntry> found) {
        Map<UUID, String> counterparties = counterparties(accountId, found);
        Map<UUID, BigDecimal> returned = returned(found);
        return found.stream().map(entry -> new StatementLine(entry.getTransaction().getId(),
                entry.getTransaction().getType(), entry.getDirection(), entry.getAmount(), entry.getBalanceAfter(),
                counterparties.get(entry.getTransaction().getId()), entry.getTransaction().getDescription(),
                entry.getTransaction().getCreatedAt(), returned.get(entry.getTransaction().getId()))).toList();
    }

    private Map<UUID, BigDecimal> returned(List<LedgerEntry> page) {
        List<UUID> transferIds = page.stream().map(LedgerEntry::getTransaction)
                .filter(transaction -> transaction.getType() == TransactionType.TRANSFER)
                .map(BankTransaction::getId).toList();
        return entries.sumReturned(transferIds).stream()
                .collect(Collectors.toMap(ReturnedTotal::transferId, ReturnedTotal::amount));
    }

    /** Two queries for the whole page, instead of one or two for every line (N+1). */
    private Map<UUID, String> counterparties(UUID accountId, List<LedgerEntry> page) {
        List<UUID> transactionIds = page.stream().map(entry -> entry.getTransaction().getId()).toList();
        List<LedgerEntry> otherSides = entries.findByTransactionIdIn(transactionIds).stream()
                .filter(entry -> !entry.getAccountId().equals(accountId)).toList();
        Map<UUID, String> numbers = accounts.accountNumbers(
                otherSides.stream().map(LedgerEntry::getAccountId).collect(Collectors.toSet()));
        return otherSides.stream().collect(Collectors.toMap(entry -> entry.getTransaction().getId(),
                entry -> numbers.get(entry.getAccountId()), (first, second) -> first));
    }

    Instant startOf(LocalDate day) {
        return day.atStartOfDay(properties.bankZone()).toInstant();
    }
}
