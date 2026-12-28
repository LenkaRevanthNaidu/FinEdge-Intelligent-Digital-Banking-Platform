package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.account.api.AccountPostings;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.DepositCompleted;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.domain.Beneficiary;
import com.finedge.transaction.domain.BeneficiaryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Decides whether money may move. LedgerService then writes it down. */
@Service
public class MoneyMovementService {

    public record TransferCommand(UUID fromAccountId, String toAccountNumber, BigDecimal amount,
                                  String description) {
    }

    public record DepositCommand(String toAccountNumber, BigDecimal amount, String description) {
    }

    private final LedgerService ledger;
    private final TransferOtpService otps;
    private final LedgerEntryRepository entries;
    private final AccountDirectory accounts;
    private final AccountPostings postings;
    private final CustomerDirectory customers;
    private final BeneficiaryRepository beneficiaries;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final TransactionProperties properties;
    private final Clock clock;

    MoneyMovementService(LedgerService ledger, TransferOtpService otps, LedgerEntryRepository entries,
                         AccountDirectory accounts, AccountPostings postings, CustomerDirectory customers, BeneficiaryRepository beneficiaries,
                         AuditService audit, EventOutbox outbox, TransactionProperties properties, Clock clock) {
        this.ledger = ledger;
        this.otps = otps;
        this.entries = entries;
        this.accounts = accounts;
        this.postings = postings;
        this.customers = customers;
        this.beneficiaries = beneficiaries;
        this.audit = audit;
        this.outbox = outbox;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * One transaction: balances, ledger entries, the audit record and the outgoing event are all saved, or none are.
     * A wrong one-time code is the exception: it moves nothing, but the failed attempt must be saved.
     */
    @Transactional(noRollbackFor = WrongOtpException.class)
    public TransactionReceipt transfer(UUID userId, String idempotencyKey, TransferCommand command, String otp) {
        Transfer transfer = lock(userId, idempotencyKey, command);
        Movement movement = transfer.movement();
        // After the lock, because a parallel copy of this request has now either finished or not started.
        // Before the rules, because a repeat must get its first answer even if a limit is used up since.
        Optional<TransactionReceipt> earlier = ledger.findEarlier(movement);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        Instant beneficiaryAddedAt = checkRules(transfer);
        otps.reasonFor(movement.amount(), beneficiaryAddedAt).ifPresent(reason -> {
            if (otp == null) {
                throw rule("OTP_REQUIRED", "This transfer needs a one-time code, because " + reason + ".");
            }
            otps.use(movement, otp);
        });

        CustomerSummary sender = transfer.sender();
        AccountRef from = transfer.from();
        AccountRef to = transfer.to();
        TransactionReceipt receipt = ledger.post(movement);
        audit.record(userId, "TRANSFER_COMPLETED", "TRANSACTION", receipt.transactionId(), Map.of());
        UUID receiverUserId = customers.findById(to.customerId()).orElseThrow().userId();
        outbox.add(TransactionEvents.TOPIC, from.id(), new TransferCompleted(receipt.transactionId(), userId,
                sender.id(), from.id(), from.accountNumber(), receiverUserId, to.accountNumber(), receipt.amount(),
                receipt.balanceAfter(), transfer.ownAccount(), beneficiaryAddedAt, receipt.createdAt()));
        return receipt;
    }

    /** Sends a code for a transfer that would succeed with it. Moves nothing. */
    @Transactional
    public SentCode sendCode(UUID userId, String idempotencyKey, TransferCommand command) {
        Transfer transfer = lock(userId, idempotencyKey, command);
        Movement movement = transfer.movement();
        if (ledger.findEarlier(movement).isPresent()
                || otps.reasonFor(movement.amount(), checkRules(transfer)).isEmpty()) {
            throw rule("OTP_NOT_NEEDED", "This transfer needs no code.");
        }
        return otps.send(movement, transfer.to().accountNumber());
    }

    private record Transfer(CustomerSummary sender, AccountRef from, AccountRef to, Movement movement) {

        boolean ownAccount() {
            return to.customerId().equals(sender.id());
        }
    }

    /** Finds both accounts, proves that the user owns the first one, and locks them. */
    private Transfer lock(UUID userId, String idempotencyKey, TransferCommand command) {
        CustomerSummary sender = customers.findByUserId(userId).orElseThrow(MoneyMovementService::accountNotFound);
        AccountRef from = accounts.findOwnedBy(command.fromAccountId(), sender.id())
                .orElseThrow(MoneyMovementService::accountNotFound);
        AccountRef to = accounts.findByNumber(command.toAccountNumber())
                .orElseThrow(MoneyMovementService::beneficiaryRequired);
        if (from.id().equals(to.id())) {
            throw rule("SAME_ACCOUNT", "Choose two different accounts.");
        }
        postings.lock(List.of(from.id(), to.id()));
        return new Transfer(sender, from, to, new Movement(TransactionType.TRANSFER, userId, idempotencyKey,
                from.id(), to.id(), command.amount(), command.description()));
    }

    /** Every rule except the one-time code. Returns when the beneficiary was added, or null for an own account. */
    private Instant checkRules(Transfer transfer) {
        UUID fromId = transfer.from().id();
        UUID toId = transfer.to().id();
        BigDecimal amount = transfer.movement().amount();
        Instant beneficiaryAddedAt = transfer.ownAccount() ? null
                : beneficiaries.findByCustomerIdAndAccountId(transfer.sender().id(), toId)
                        .map(Beneficiary::getCreatedAt).orElseThrow(MoneyMovementService::beneficiaryRequired);
        checkLimits(fromId, amount);
        // Before the code is asked for, so nobody types a code for a transfer that cannot work.
        postings.requireCanMove(fromId, toId, amount);
        return beneficiaryAddedAt;
    }

    /** Simulated cash handed to a bank employee. It is how money first enters FinEdge. */
    @Transactional
    public TransactionReceipt deposit(UUID employeeId, String idempotencyKey, DepositCommand command) {
        AccountRef to = accounts.findByNumber(command.toAccountNumber())
                .filter(account -> customers.findById(account.customerId())
                        .filter(owner -> owner.isAssignedTo(employeeId)).isPresent())
                .orElseThrow(MoneyMovementService::accountNotFound);
        Movement movement = new Movement(TransactionType.DEPOSIT, employeeId, idempotencyKey,
                AccountPostings.CASH_ACCOUNT_ID, to.id(), command.amount(), command.description());

        postings.lock(List.of(AccountPostings.CASH_ACCOUNT_ID, to.id()));
        Optional<TransactionReceipt> earlier = ledger.findEarlier(movement);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        if (command.amount().compareTo(properties.depositLimit()) > 0) {
            throw rule("DEPOSIT_LIMIT_EXCEEDED",
                    "One deposit can be at most " + properties.depositLimit().toPlainString() + ".");
        }
        TransactionReceipt receipt = ledger.post(movement);
        audit.record(employeeId, "DEPOSIT_COMPLETED", "TRANSACTION", receipt.transactionId(), Map.of());
        UUID ownerUserId = customers.findById(to.customerId()).orElseThrow().userId();
        outbox.add(TransactionEvents.TOPIC, to.id(), new DepositCompleted(receipt.transactionId(), ownerUserId,
                to.accountNumber(), receipt.amount()));
        return receipt;
    }

    /** Runs while the sender's row is locked, so parallel transfers cannot both use the last of the limit. */
    private void checkLimits(UUID fromAccountId, BigDecimal amount) {
        if (amount.compareTo(properties.transferLimit()) > 0) {
            throw rule("TRANSFER_LIMIT_EXCEEDED",
                    "One transfer can be at most " + properties.transferLimit().toPlainString() + ".");
        }
        Instant startOfToday = LocalDate.now(clock.withZone(properties.bankZone()))
                .atStartOfDay(properties.bankZone()).toInstant();
        BigDecimal sentToday = Optional.ofNullable(entries.sumTransfersOut(fromAccountId, startOfToday))
                .orElse(BigDecimal.ZERO);
        if (sentToday.add(amount).compareTo(properties.dailyTransferLimit()) > 0) {
            throw rule("DAILY_LIMIT_EXCEEDED", "An account can send at most "
                    + properties.dailyTransferLimit().toPlainString() + " a day.");
        }
    }

    private static ApiException rule(String code, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    private static ApiException accountNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found.");
    }

    /** The same answer for an unknown number, so transfers cannot be used to search for accounts. */
    private static ApiException beneficiaryRequired() {
        return rule("BENEFICIARY_REQUIRED", "Add this account as a beneficiary first.");
    }
}
