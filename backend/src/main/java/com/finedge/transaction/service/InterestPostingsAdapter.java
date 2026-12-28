package com.finedge.transaction.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountPostings;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.transaction.api.InterestPostings;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.InterestPaid;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository.AccountTotal;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
class InterestPostingsAdapter implements InterestPostings {

    private final LedgerService ledger;
    private final LedgerEntryRepository entries;
    private final AccountPostings postings;
    private final AccountDirectory accounts;
    private final EventOutbox outbox;

    InterestPostingsAdapter(LedgerService ledger, LedgerEntryRepository entries, AccountPostings postings,
                            AccountDirectory accounts, EventOutbox outbox) {
        this.ledger = ledger;
        this.entries = entries;
        this.postings = postings;
        this.accounts = accounts;
        this.outbox = outbox;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> balancesBefore(Collection<UUID> accountIds, Instant moment) {
        return entries.findBalancesBefore(accountIds, moment).stream()
                .collect(Collectors.toMap(AccountTotal::accountId, AccountTotal::balance));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> pay(UUID accountId, UUID ownerUserId, BigDecimal amount, LocalDate upTo) {
        postings.lock(List.of(AccountPostings.INTEREST_ACCOUNT_ID, accountId));
        if (!accounts.isActive(accountId)) {
            return Optional.empty();
        }
        TransactionReceipt receipt = ledger.post(new Movement(TransactionType.INTEREST, ownerUserId,
                "interest:" + accountId + ":" + upTo, AccountPostings.INTEREST_ACCOUNT_ID, accountId, amount,
                "Savings interest up to " + upTo));
        outbox.add(TransactionEvents.TOPIC, accountId, new InterestPaid(receipt.transactionId(), ownerUserId,
                receipt.toAccountNumber(), receipt.amount()));
        return Optional.of(receipt.transactionId());
    }
}
