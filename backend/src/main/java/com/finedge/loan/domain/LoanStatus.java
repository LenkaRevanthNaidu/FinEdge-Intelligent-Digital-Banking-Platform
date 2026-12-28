package com.finedge.loan.domain;

/** PENDING becomes REJECTED or ACTIVE. ACTIVE becomes CLOSED with the last instalment. */
public enum LoanStatus {
    PENDING, REJECTED, ACTIVE, CLOSED
}
