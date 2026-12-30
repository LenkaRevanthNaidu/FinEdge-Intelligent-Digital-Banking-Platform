package com.finedge.transaction.service;

import java.time.Instant;

/**
 * emailedTo is the confirmed address the code goes to. Without one, simulatedSms stands in for the customer's
 * phone. Both are null when the address is not confirmed and finedge.transactions.otp.show-code is off.
 */
public record SentCode(Instant expiresAt, String simulatedSms, String emailedTo) {
}
