package com.finedge.account.service;

import com.finedge.account.api.OwnAccounts;
import com.finedge.account.domain.AccountStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class OwnAccountsAdapter implements OwnAccounts {

    private final AccountService accounts;

    OwnAccountsAdapter(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public List<OwnAccount> of(UUID userId) {
        return accounts.listOwn(userId).stream().map(account -> new OwnAccount(account.getId(),
                account.getAccountNumber(), account.getAccountType().name(),
                account.getStatus() == AccountStatus.FROZEN, account.getBalance())).toList();
    }
}
