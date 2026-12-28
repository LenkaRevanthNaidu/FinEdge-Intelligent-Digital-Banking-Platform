package com.finedge.account.service;

import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.AccountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** calculatedAt tells the customer how old these numbers are. */
public record AccountSummary(String holderName, BigDecimal totalBalance, List<Item> accounts, Instant calculatedAt) {

    /** Account numbers are shortened, so the cache holds as little as possible. */
    public record Item(UUID id, String maskedNumber, AccountType type, AccountStatus status, BigDecimal balance) {
    }
}
