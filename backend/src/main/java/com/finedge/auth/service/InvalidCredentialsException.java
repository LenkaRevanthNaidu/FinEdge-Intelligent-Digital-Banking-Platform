package com.finedge.auth.service;

import com.finedge.common.error.ApiException;
import org.springframework.http.HttpStatus;

/** One message for every login failure, so callers cannot learn which emails exist or are locked. */
public class InvalidCredentialsException extends ApiException {

    public InvalidCredentialsException() {
        super(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Email or password is incorrect.");
    }
}
