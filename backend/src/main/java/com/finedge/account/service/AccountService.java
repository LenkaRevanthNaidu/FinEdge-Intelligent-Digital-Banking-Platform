package com.finedge.account.service;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountNumber;
import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.AccountType;
import com.finedge.account.domain.BankAccount;
import com.finedge.account.domain.BankAccountRepository;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {

    private final BankAccountRepository accounts;
    private final AccountDirectory directory;
    private final CustomerDirectory customers;
    private final AuditService audit;
    private final AccountChanges changes;

    AccountService(BankAccountRepository accounts, AccountDirectory directory, CustomerDirectory customers,
                   AuditService audit, AccountChanges changes) {
        this.accounts = accounts;
        this.directory = directory;
        this.customers = customers;
        this.audit = audit;
        this.changes = changes;
    }

    @Transactional
    public BankAccount open(UUID userId, AccountType type) {
        CustomerSummary customer = customers.findByUserId(userId).orElseThrow(AccountService::customerNotFound);
        if (type == AccountType.INTERNAL) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ACCOUNT_TYPE", "Choose SAVINGS or CURRENT.");
        }
        if (!customer.kycVerified()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "KYC_REQUIRED",
                    "Your KYC must be verified before you can open an account.");
        }
        if (accounts.existsByCustomerIdAndAccountType(customer.id(), type)) {
            throw alreadyOpen(type);
        }
        BankAccount account = new BankAccount(AccountNumber.fromSequence(accounts.nextAccountSequence()),
                customer.id(), type);
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException ex) {
            // Two requests passed the check together. uk_bank_accounts_customer_type stopped the second.
            throw alreadyOpen(type);
        }
        changes.announce(account);
        audit.record(userId, "ACCOUNT_OPENED", "BANK_ACCOUNT", account.getId(), Map.of("type", type.name()));
        return account;
    }

    @Transactional(readOnly = true)
    public List<BankAccount> listOwn(UUID userId) {
        CustomerSummary customer = customers.findByUserId(userId).orElseThrow(AccountService::customerNotFound);
        return accounts.findByCustomerIdOrderByCreatedAt(customer.id());
    }

    @Transactional(readOnly = true)
    public List<BankAccount> listForAssignedCustomer(UUID employeeId, UUID customerId) {
        CustomerSummary customer = customers.findById(customerId)
                .filter(found -> found.isAssignedTo(employeeId)).orElseThrow(AccountService::customerNotFound);
        return accounts.findByCustomerIdOrderByCreatedAt(customer.id());
    }

    @Transactional(readOnly = true)
    public BankAccount get(UUID userId, UUID accountId) {
        return directory.findVisibleTo(accountId, userId).flatMap(ref -> accounts.findById(ref.id()))
                .orElseThrow(AccountService::notFound);
    }

    /** Takes the same row lock as a transfer, so a freeze never lands in the middle of one. */
    @Transactional
    public BankAccount changeStatus(UUID employeeId, UUID accountId, AccountStatus status, String reason) {
        directory.findVisibleTo(accountId, employeeId).orElseThrow(AccountService::notFound);
        BankAccount account = accounts.lockAll(List.of(accountId)).getFirst();
        account.changeStatus(status);
        changes.announce(account);
        audit.record(employeeId, "ACCOUNT_STATUS_CHANGED", "BANK_ACCOUNT", accountId,
                Map.of("status", status.name(), "reason", reason.strip()));
        return account;
    }

    private static ApiException alreadyOpen(AccountType type) {
        return new ApiException(HttpStatus.CONFLICT, "ACCOUNT_ALREADY_OPEN",
                "You already have a " + type.name().toLowerCase(Locale.ROOT) + " account.");
    }

    private static ApiException customerNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Customer not found.");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "Account not found.");
    }
}
