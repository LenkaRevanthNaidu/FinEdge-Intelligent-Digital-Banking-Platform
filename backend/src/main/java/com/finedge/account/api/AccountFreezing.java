package com.finedge.account.api;

import java.util.UUID;

/** For the fraud module. Both methods join the caller's transaction. */
public interface AccountFreezing {

    /** Returns false if the account was already frozen, for example by a bank employee. */
    boolean freeze(UUID accountId, UUID actorUserId, String reason);

    void unfreeze(UUID accountId, UUID actorUserId, String reason);
}
