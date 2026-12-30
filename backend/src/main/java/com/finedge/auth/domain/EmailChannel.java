package com.finedge.auth.domain;

/** How a confirmation code reached the customer. Only MAIL proves that the address is theirs. */
public enum EmailChannel {
    MAIL, TEST_INBOX, SCREEN
}
