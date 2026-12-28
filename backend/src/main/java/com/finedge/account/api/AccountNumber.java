package com.finedge.account.api;

/** Twelve digits: a 1, a ten-digit sequence and a Luhn check digit that catches most typing mistakes. */
public final class AccountNumber {

    private static final String BANK_PREFIX = "1";

    private AccountNumber() {
    }

    public static String fromSequence(long sequence) {
        String body = BANK_PREFIX + "%010d".formatted(sequence);
        return body + (10 - luhnSum(body + "0") % 10) % 10;
    }

    public static boolean isValid(String number) {
        return number.matches("[0-9]{12}") && luhnSum(number) % 10 == 0;
    }

    /** From the right, double every second digit. A doubled digit above 9 counts as its two digits added. */
    private static int luhnSum(String digits) {
        int sum = 0;
        for (int fromRight = 0; fromRight < digits.length(); fromRight++) {
            int digit = digits.charAt(digits.length() - 1 - fromRight) - '0';
            if (fromRight % 2 == 1) {
                digit *= 2;
            }
            sum += digit > 9 ? digit - 9 : digit;
        }
        return sum;
    }
}
