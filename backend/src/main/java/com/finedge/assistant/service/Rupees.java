package com.finedge.assistant.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money as text the Indian way: ₹1,00,000 and ₹1,500.50. Java's NumberFormat cannot group digits like this. */
final class Rupees {

    private Rupees() {
    }

    static String format(BigDecimal amount) {
        String[] parts = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString().split("\\.");
        String whole = parts[0].replaceAll("(\\d)(?=(\\d\\d)+\\d$)", "$1,");
        return "₹" + whole + (parts[1].equals("00") ? "" : "." + parts[1]);
    }
}
