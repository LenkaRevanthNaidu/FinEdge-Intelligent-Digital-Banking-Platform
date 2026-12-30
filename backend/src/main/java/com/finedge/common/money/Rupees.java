package com.finedge.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money as text with Indian commas. Java's NumberFormat cannot group digits like this. */
public final class Rupees {

    private Rupees() {
    }

    /** For a sentence: ₹1,00,000 and ₹1,500.50. */
    public static String format(BigDecimal amount) {
        String exact = exact(amount);
        return "₹" + (exact.endsWith(".00") ? exact.substring(0, exact.length() - 3) : exact);
    }

    /** For a column of numbers: 1,00,000.00 and 1,500.50. */
    public static String exact(BigDecimal amount) {
        String[] parts = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString().split("\\.");
        return parts[0].replaceAll("(\\d)(?=(\\d\\d)+\\d$)", "$1,") + "." + parts[1];
    }
}
