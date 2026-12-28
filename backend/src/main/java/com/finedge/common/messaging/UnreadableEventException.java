package com.finedge.common.messaging;

/** Broken JSON stays broken, so consumers send it to the dead-letter topic without retrying. */
public class UnreadableEventException extends RuntimeException {

    UnreadableEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
