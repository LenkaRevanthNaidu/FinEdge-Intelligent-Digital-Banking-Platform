package com.finedge.assistant.domain;

/** A piece of a policy document behind an answer. The number is the one in the answer, such as [2]. */
public record Source(int number, String document, String section, String text) {
}
