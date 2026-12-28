package com.finedge.transaction.service;

import com.finedge.account.api.AccountPostings;
import com.finedge.transaction.domain.BankTransactionRepository;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository.AccountTotal;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Recalculates every balance from the ledger and compares it with the stored one. It only reports. */
@Service
public class ReconciliationService {

    public record BalanceMismatch(UUID accountId, BigDecimal storedBalance, BigDecimal ledgerBalance) {
    }

    /** sumOfAllBalances includes the bank's own accounts, so it must be exactly zero. */
    public record ReconciliationReport(Instant checkedAt, boolean balanced, int accountsChecked,
                                       long transactionsChecked, BigDecimal sumOfAllBalances,
                                       List<BalanceMismatch> mismatches, List<UUID> unbalancedTransactions) {
    }

    private final AccountPostings accounts;
    private final LedgerEntryRepository entries;
    private final BankTransactionRepository transactions;
    private final Clock clock;

    ReconciliationService(AccountPostings accounts, LedgerEntryRepository entries,
                          BankTransactionRepository transactions, Clock clock) {
        this.accounts = accounts;
        this.entries = entries;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * REPEATABLE_READ gives every query below the same snapshot. With the default isolation, a transfer
     * finishing between two of them would look like an error.
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReconciliationReport reconcile() {
        Map<UUID, BigDecimal> stored = accounts.storedBalances();
        Map<UUID, BigDecimal> calculated = entries.sumByAccount().stream()
                .collect(Collectors.toMap(AccountTotal::accountId, AccountTotal::balance));
        List<BalanceMismatch> mismatches = stored.entrySet().stream()
                .map(account -> new BalanceMismatch(account.getKey(), account.getValue(),
                        calculated.getOrDefault(account.getKey(), BigDecimal.ZERO)))
                .filter(pair -> pair.storedBalance().compareTo(pair.ledgerBalance()) != 0)
                .toList();
        List<UUID> unbalanced = transactions.findUnbalanced();
        BigDecimal sum = stored.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean balanced = mismatches.isEmpty() && unbalanced.isEmpty() && sum.signum() == 0;
        return new ReconciliationReport(clock.instant(), balanced, stored.size(), transactions.count(), sum,
                mismatches, unbalanced);
    }
}
