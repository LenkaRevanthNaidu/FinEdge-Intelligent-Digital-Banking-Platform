package com.finedge.notification.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.web.util.HtmlUtils;

/**
 * One mail. The part tells apart two mails of one event, such as the debit and the credit of a transfer.
 * Never put a password, the code of a transfer or a whole account number in here.
 */
record EmailMessage(String part, UUID userId, String subject, String intro, Map<String, String> details,
                    String advice) {

    private static final String FOOTER =
            "FinEdge is a simulated bank made for learning. No real money moved. Please do not reply to this mail.";

    EmailMessage {
        details = new LinkedHashMap<>(details);   // keeps the order, which Map.copyOf would not
    }

    /** For mail programs that show no HTML. */
    String text() {
        String rows = details.entrySet().stream().map(row -> row.getKey() + ": " + row.getValue())
                .collect(Collectors.joining("\n"));
        return "%s\n\n%s\n\n%s\n\n--\n%s\n".formatted(intro, rows, advice, FOOTER);
    }

    /** Styles are inside the tags, because many mail programs remove a style sheet. */
    String html() {
        String rows = details.entrySet().stream().map(row -> """
                <tr><td style="padding:8px 16px 8px 0;color:#5b6b63">%s</td>\
                <td style="padding:8px 0;font-weight:600;word-break:break-word">%s</td></tr>
                """.formatted(safe(row.getKey()), safe(row.getValue()))).collect(Collectors.joining());
        return """
                <!DOCTYPE html>
                <html lang="en"><body style="margin:0;padding:24px;background:#f2f5f3;\
                font-family:Arial,sans-serif;font-size:15px;color:#17231d">
                <div style="max-width:520px;margin:0 auto;background:#ffffff;border-radius:8px;overflow:hidden">
                <div style="background:#0b5d3b;color:#ffffff;padding:16px 24px;font-size:20px;font-weight:700">FinEdge</div>
                <div style="padding:24px">
                <p style="margin:0 0 16px">%s</p>
                <table style="border-collapse:collapse;margin:0 0 16px">%s</table>
                <p style="margin:0">%s</p>
                </div>
                <div style="padding:16px 24px;background:#f2f5f3;color:#5b6b63;font-size:12px">%s</div>
                </div></body></html>
                """.formatted(safe(intro), rows, safe(advice), FOOTER);
    }

    private static String safe(String value) {
        return HtmlUtils.htmlEscape(value);
    }
}
