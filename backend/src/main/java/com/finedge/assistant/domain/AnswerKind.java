package com.finedge.assistant.domain;

public enum AnswerKind {
    /** Written by the LLM from the policy text, with at least one source. */
    ANSWERED,
    /** Written by Java from the customer's own accounts or loans. This text never goes to the LLM. */
    ACCOUNT_DATA,
    /** The policy text itself, because the LLM is off, did not answer or named no source. */
    PASSAGES,
    /** The policies say nothing about this. */
    NOT_FOUND,
    /** A friendly reply to a greeting or thanks, written by Java. */
    SMALL_TALK
}
