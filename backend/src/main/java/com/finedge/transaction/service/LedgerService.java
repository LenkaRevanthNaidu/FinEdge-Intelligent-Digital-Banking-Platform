package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountPostings;
import com.finedge.common.error.ApiException;
import com.finedge.transaction.domain.BankTransaction;
import com.finedge.transaction.domain.BankTransactionRepository;
import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.domain.LedgerEntry;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Double-entry bookkeeping: every movement takes from one account exactly what it gives to another. */
@Service
class LedgerService {

    /**
     * idempotencyKey is chosen by the client, once per intended movement. The last two are for reversals:
     * the transfer being reversed, and whether the money moves although an account is frozen.
     */
    record Movement(TransactionType type, UUID userId, String idempotencyKey, UUID fromAccountId, UUID toAccountId,
                    BigDecimal amount, String description, UUID reversesTransactionId, boolean evenIfFrozen) {

        Movement(TransactionType type, UUID userId, String idempotencyKey, UUID fromAccountId, UUID toAccountId,
                 BigDecimal amount, String description) {
            this(type, userId, idempotencyKey, fromAccountId, toAccountId, amount, description, null, false);
        }
    }

    private final BankTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final AccountPostings postings;
    private final AccountDirectory accounts;
    private final Clock clock;

    LedgerService(BankTransactionRepository transactions, LedgerEntryRepository entries, AccountPostings postings,
                  AccountDirectory accounts, Clock clock) {
        this.transactions = transactions;
        this.entries = entries;
        this.postings = postings;
        this.accounts = accounts;
        this.clock = clock;
    }

    /** The accounts must already be locked. MANDATORY: a posting outside a transaction is refused. */
    @Transactional(propagation = Propagation.MANDATORY)
    public TransactionReceipt post(Movement movement) {
        BankTransaction transaction;
        try {
            transaction = transactions.saveAndFlush(new BankTransaction(movement.type(), movement.userId(),
                    movement.idempotencyKey(), movement.description(), movement.reversesTransactionId(),
                    clock.instant()));
        } catch (DataIntegrityViolationException ex) {
            // The same key arrived at the same moment for different accounts, so the row lock did not
            // make them wait for each other. The unique constraint did.
            throw keyReused();
        }
        BigDecimal fromBalance = movement.evenIfFrozen()
                ? postings.debitEvenIfFrozen(movement.fromAccountId(), movement.amount())
                : postings.debit(movement.fromAccountId(), movement.amount());
        BigDecimal toBalance = movement.evenIfFrozen()
                ? postings.creditEvenIfFrozen(movement.toAccountId(), movement.amount())
                : postings.credit(movement.toAccountId(), movement.amount());
        LedgerEntry debit = entries.save(new LedgerEntry(transaction, movement.fromAccountId(),
                EntryDirection.DEBIT, movement.amount(), fromBalance));
        LedgerEntry credit = entries.save(new LedgerEntry(transaction, movement.toAccountId(),
                EntryDirection.CREDIT, movement.amount(), toBalance));
        return receipt(transaction, debit, credit, false);
    }

    /**
     * The first result, if this user already sent this key. Changing the amount or an account under an
     * old key is refused, because answering "done" would be untrue.
     */
    @Transactional(readOnly = true)
    public Optional<TransactionReceipt> findEarlier(Movement movement) {
        return transactions.findByInitiatedByAndIdempotencyKey(movement.userId(), movement.idempotencyKey())
                .map(earlier -> {
                    List<LedgerEntry> sides = entries.findByTransactionIdOrderById(earlier.getId());
                    LedgerEntry debit = sides.getFirst();
                    LedgerEntry credit = sides.getLast();
                    boolean same = earlier.getType() == movement.type()
                            && debit.getAccountId().equals(movement.fromAccountId())
                            && credit.getAccountId().equals(movement.toAccountId())
                            && debit.getAmount().compareTo(movement.amount()) == 0;
                    if (!same) {
                        throw keyReused();
                    }
                    return receipt(earlier, debit, credit, true);
                });
    }

    private TransactionReceipt receipt(BankTransaction transaction, LedgerEntry debit, LedgerEntry credit,
                                       boolean replayed) {
        Map<UUID, String> numbers = accounts.accountNumbers(List.of(debit.getAccountId(), credit.getAccountId()));
        LedgerEntry callerSide = switch (transaction.getType()) {
            case DEPOSIT, LOAN_DISBURSEMENT, TOP_UP, INTEREST, REVERSAL -> credit;
            case TRANSFER, LOAN_REPAYMENT, LATE_FEE -> debit;
        };
        return new TransactionReceipt(transaction.getId(), transaction.getType(),
                numbers.get(debit.getAccountId()), numbers.get(credit.getAccountId()), debit.getAmount(),
                transaction.getDescription(), callerSide.getBalanceAfter(), transaction.getCreatedAt(), replayed);
    }

    static ApiException keyReused() {
        return new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED",
                "This Idempotency-Key was already used for a different request.");
    }
}
