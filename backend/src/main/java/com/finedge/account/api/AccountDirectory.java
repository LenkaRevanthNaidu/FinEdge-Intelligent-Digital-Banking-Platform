package com.finedge.account.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Finding accounts. Balances are left out on purpose: lock first, through AccountPostings. */
public interface AccountDirectory {

    record AccountRef(UUID id, String accountNumber, UUID customerId) {
    }

    Optional<AccountRef> findOwnedBy(UUID accountId, UUID customerId);

    /** For work inside the bank. It does not check who is asking. */
    Optional<AccountRef> findById(UUID accountId);

    /** Customer accounts only. The bank's internal accounts are never found by number. */
    Optional<AccountRef> findByNumber(String accountNumber);

    /** An account the user may look at, as its owner or as the employee assigned to the owner. */
    Optional<AccountRef> findVisibleTo(UUID accountId, UUID userId);

    /** False for a frozen account. Only a hint for the user: the real check is made after the lock. */
    boolean isActive(UUID accountId);

    /** Every savings account, for daily interest. */
    List<AccountRef> savingsAccounts();

    /** Account numbers by account id. */
    Map<UUID, String> accountNumbers(Collection<UUID> accountIds);
}
