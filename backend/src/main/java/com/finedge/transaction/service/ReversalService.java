package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.account.api.AccountPostings;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.TransferReversed;
import com.finedge.transaction.api.TransferReversals;
import com.finedge.transaction.domain.BankTransaction;
import com.finedge.transaction.domain.BankTransactionRepository;
import com.finedge.transaction.domain.LedgerEntry;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository.ReturnedTotal;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Undoes a transfer without touching it. The receiver may have spent the money, so a reversal takes what is
 * there, up to the missing amount, and can be repeated later for the rest. No balance becomes negative and
 * the bank does not pay the difference.
 */
@Service
public class ReversalService implements TransferReversals {

    private final LedgerService ledger;
    private final BankTransactionRepository transactions;
    private final LedgerEntryRepository entries;
    private final AccountDirectory accounts;
    private final AccountPostings postings;
    private final CustomerDirectory customers;
    private final AuditService audit;
    private final EventOutbox outbox;

    ReversalService(LedgerService ledger, BankTransactionRepository transactions, LedgerEntryRepository entries,
                    AccountDirectory accounts, AccountPostings postings, CustomerDirectory customers,
                    AuditService audit, EventOutbox outbox) {
        this.ledger = ledger;
        this.transactions = transactions;
        this.entries = entries;
        this.accounts = accounts;
        this.postings = postings;
        this.customers = customers;
        this.audit = audit;
        this.outbox = outbox;
    }

    /** For a customer who paid the wrong person. Only the employee assigned to the sender may do it. */
    @Transactional
    public Reversal reverseWrongTransfer(UUID employeeId, String idempotencyKey, UUID transferId, String reason) {
        Sides sides = sides(transferId);
        accounts.findVisibleTo(sides.sender().id(), employeeId).orElseThrow(ReversalService::transferNotFound);
        return reverse(employeeId, idempotencyKey, transferId, sides, false,
                Map.of("cause", "WRONG_TRANSFER", "reason", reason, "receiverAgreed", true));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Reversal reverseFraud(UUID analystId, String idempotencyKey, UUID transferId) {
        return reverse(analystId, idempotencyKey, transferId, sides(transferId), true, Map.of("cause", "FRAUD"));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> returned(Collection<UUID> transferIds) {
        return entries.sumReturned(transferIds).stream()
                .collect(Collectors.toMap(ReturnedTotal::transferId, ReturnedTotal::amount));
    }

    private Reversal reverse(UUID actorId, String idempotencyKey, UUID transferId, Sides sides, boolean fraud,
                             Map<String, Object> auditDetails) {
        AccountRef sender = sides.sender();
        AccountRef receiver = sides.receiver();
        postings.lock(List.of(sender.id(), receiver.id()));
        // Everything below is read after the lock, so two reversals at once cannot return the money twice.
        BigDecimal returnedBefore = returned(List.of(transferId)).getOrDefault(transferId, BigDecimal.ZERO);
        Optional<BankTransaction> earlier =
                transactions.findByInitiatedByAndIdempotencyKey(actorId, idempotencyKey);
        if (earlier.isPresent()) {
            return replay(earlier.get(), transferId, sides.amount(), returnedBefore);
        }
        BigDecimal missing = sides.amount().subtract(returnedBefore);
        if (missing.signum() == 0) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_REVERSED", "This transfer was already returned in full.");
        }
        BigDecimal amount = missing.min(postings.balance(receiver.id()));
        if (amount.signum() == 0) {
            throw rule("NOTHING_TO_RETURN", "The receiving account is empty, so nothing can be returned now.");
        }

        TransactionReceipt receipt = ledger.post(new Movement(TransactionType.REVERSAL, actorId, idempotencyKey,
                receiver.id(), sender.id(), amount, "Returned transfer", transferId, fraud));
        audit.record(actorId, "TRANSFER_REVERSED", "TRANSACTION", transferId, auditDetails);
        outbox.add(TransactionEvents.TOPIC, sender.id(), new TransferReversed(receipt.transactionId(), transferId,
                userOf(sender), sender.accountNumber(), userOf(receiver), receiver.accountNumber(), amount,
                sender.customerId().equals(receiver.customerId())));
        return new Reversal(receipt.transactionId(), transferId, amount, returnedBefore.add(amount),
                missing.subtract(amount), false);
    }

    /** The amount is not compared, because the caller never chose one. */
    private Reversal replay(BankTransaction earlier, UUID transferId, BigDecimal transferred, BigDecimal returned) {
        if (!transferId.equals(earlier.getReversesTransactionId())) {
            throw LedgerService.keyReused();
        }
        BigDecimal amount = entries.findByTransactionIdOrderById(earlier.getId()).getFirst().getAmount();
        return new Reversal(earlier.getId(), transferId, amount, returned, transferred.subtract(returned), true);
    }

    private record Sides(AccountRef sender, AccountRef receiver, BigDecimal amount) {
    }

    private Sides sides(UUID transferId) {
        BankTransaction transfer = transactions.findById(transferId)
                .filter(found -> found.getType() == TransactionType.TRANSFER)
                .orElseThrow(ReversalService::transferNotFound);
        List<LedgerEntry> sides = entries.findByTransactionIdOrderById(transfer.getId());
        return new Sides(accounts.findById(sides.getFirst().getAccountId()).orElseThrow(),
                accounts.findById(sides.getLast().getAccountId()).orElseThrow(), sides.getFirst().getAmount());
    }

    private UUID userOf(AccountRef account) {
        return customers.findById(account.customerId()).orElseThrow().userId();
    }

    private static ApiException rule(String code, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    /** The same answer for an unknown id, another customer's transfer and anything that is not a transfer. */
    private static ApiException transferNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TRANSFER_NOT_FOUND", "Transfer not found.");
    }
}
