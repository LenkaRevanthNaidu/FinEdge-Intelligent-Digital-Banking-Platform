package com.finedge.account.service;

import com.finedge.account.domain.BankAccount;
import com.finedge.account.domain.BankAccountRepository;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Cache-aside: look in Redis first, otherwise read the database and keep the answer for a minute. */
@Service
public class AccountSummaryService {

    public static final String CACHE = "account-summaries";

    private final BankAccountRepository accounts;
    private final CustomerDirectory customers;
    private final Clock clock;

    AccountSummaryService(BankAccountRepository accounts, CustomerDirectory customers, Clock clock) {
        this.accounts = accounts;
        this.customers = customers;
        this.clock = clock;
    }

    /** On a hit Spring returns the cached value and this method does not run at all. */
    @Cacheable(cacheNames = CACHE, key = "#userId")
    public AccountSummary forUser(UUID userId) {
        CustomerSummary customer = customers.findByUserId(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found."));
        List<BankAccount> owned = accounts.findByCustomerIdOrderByCreatedAt(customer.id());
        BigDecimal total = owned.stream().map(BankAccount::getBalance)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new AccountSummary(customer.fullName(), total, owned.stream().map(AccountSummaryService::item).toList(),
                clock.instant());
    }

    /**
     * After the commit, never before: otherwise a reader could put the old balance back at once. A reader
     * that started before the commit still can, in a rare moment. The time to live limits that.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @CacheEvict(cacheNames = CACHE, key = "#change.ownerUserId()")
    public void forget(AccountChanged change) {
        // The annotation does the work.
    }

    private static AccountSummary.Item item(BankAccount account) {
        String number = account.getAccountNumber();
        return new AccountSummary.Item(account.getId(), "****" + number.substring(number.length() - 4),
                account.getAccountType(), account.getStatus(), account.getBalance());
    }
}
