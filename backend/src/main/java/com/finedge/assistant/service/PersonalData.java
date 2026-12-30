package com.finedge.assistant.service;

import java.util.regex.Pattern;

/** Hides what a customer should not have typed, before it is stored or sent to the LLM. */
final class PersonalData {

    // ++ and ,}+ never step back, so a very long text cannot fill the stack and end in a StackOverflowError.
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)++");
    /** Nine digits or more, also with spaces or dashes: account, card and phone numbers. Amounts are shorter. */
    private static final Pattern LONG_NUMBER = Pattern.compile("\\+?\\d(?:[ -]?\\d){8,}+");
    /** Capital letters and at least five digits in one word, such as a passport, or an Indian tax number (PAN). */
    private static final Pattern DOCUMENT_NUMBER = Pattern.compile(
            "\\b(?:(?=\\w*[A-Z])(?=(?:\\w*?\\d){5})[A-Z0-9]{7,}|[A-Z]{5}\\d{4}[A-Z])\\b");

    private PersonalData() {
    }

    static String mask(String text) {
        String masked = EMAIL.matcher(text).replaceAll("[hidden email]");
        masked = LONG_NUMBER.matcher(masked).replaceAll("[hidden number]");
        return DOCUMENT_NUMBER.matcher(masked).replaceAll("[hidden number]");
    }
}
