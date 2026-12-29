package com.finedge.transaction.service;

import com.finedge.common.error.ApiException;
import org.springframework.http.HttpStatus;

/** Its own class, so that transactions can save the failed attempt although this is thrown. */
class WrongOtpException extends ApiException {

    WrongOtpException(int attemptsLeft) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, "OTP_WRONG", attemptsLeft == 0
                ? "Wrong code. Ask for a new one."
                : "Wrong code. Attempts left: " + attemptsLeft + ".");
    }
}
