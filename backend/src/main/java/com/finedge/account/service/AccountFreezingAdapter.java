package com.finedge.account.service;

import com.finedge.account.api.AccountFreezing;
import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.BankAccount;
import com.finedge.account.domain.BankAccountRepository;
import com.finedge.common.audit.AuditService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Who may freeze is decided by the caller, here the fraud module. */
@Service
class AccountFreezingAdapter implements AccountFreezing {

    private final BankAccountRepository accounts;
    private final AuditService audit;
    private final AccountChanges changes;

    AccountFreezingAdapter(BankAccountRepository accounts, AuditService audit, AccountChanges changes) {
        this.accounts = accounts;
        this.audit = audit;
        this.changes = changes;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean freeze(UUID accountId, UUID actorUserId, String reason) {
        return change(accountId, AccountStatus.FROZEN, actorUserId, reason);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void unfreeze(UUID accountId, UUID actorUserId, String reason) {
        change(accountId, AccountStatus.ACTIVE, actorUserId, reason);
    }

    private boolean change(UUID accountId, AccountStatus status, UUID actorUserId, String reason) {
        BankAccount account = accounts.lockAll(List.of(accountId)).getFirst();
        if (account.getStatus() == status) {
            return false;
        }
        account.changeStatus(status);
        changes.announce(account);
        audit.record(actorUserId, "ACCOUNT_STATUS_CHANGED", "BANK_ACCOUNT", accountId,
                Map.of("status", status.name(), "reason", reason));
        return true;
    }
}
