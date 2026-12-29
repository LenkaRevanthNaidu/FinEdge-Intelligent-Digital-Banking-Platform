package com.finedge.account.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Read-only, for showing. A balance from here must never decide about a payment: lock first, through AccountPostings. */
public interface OwnAccounts {

    record OwnAccount(UUID id, String accountNumber, String type, boolean frozen, BigDecimal balance) {
    }

    List<OwnAccount> of(UUID userId);
}
