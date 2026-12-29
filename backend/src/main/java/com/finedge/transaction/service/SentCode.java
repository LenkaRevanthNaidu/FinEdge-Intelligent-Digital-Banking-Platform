package com.finedge.transaction.service;

import java.time.Instant;

/** simulatedSms stands in for the customer's phone. It is null when finedge.transactions.otp.show-code is off. */
public record SentCode(Instant expiresAt, String simulatedSms) {
}
