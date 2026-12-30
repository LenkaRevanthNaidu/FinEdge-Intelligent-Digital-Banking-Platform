package com.finedge.transaction.api;

import java.util.Optional;
import java.util.UUID;

/** Makes the one-time code of a transfer when its mail is sent, so the code is never readable in Kafka. */
public interface TransferCodes {

    /** Empty when the code was already made or its time is over. Call it in the transaction that sends the mail. */
    Optional<String> newCode(UUID otpId);
}
