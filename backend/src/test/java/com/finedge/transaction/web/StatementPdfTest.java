package com.finedge.transaction.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.AccountStatementService.AccountStatement;
import com.finedge.transaction.service.StatementService.StatementLine;
import com.finedge.transaction.service.TransactionProperties;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

/** Draws real files and reads their text back. */
class StatementPdfTest {

    /** 1 December in India, but still 30 November in UTC. */
    private static final Instant JUST_AFTER_MIDNIGHT = Instant.parse("2026-11-30T18:31:00Z");

    private StatementPdf pdf;

    @BeforeEach
    void setUp() {
        TransactionProperties properties = mock(TransactionProperties.class);
        when(properties.bankZone()).thenReturn(ZoneId.of("Asia/Kolkata"));
        pdf = new StatementPdf(properties);
    }

    @Test
    void showsWhoseAccountItIsAndEveryNumber() throws IOException {
        String text = textOf(pdf.render(statement(List.of(
                line(EntryDirection.CREDIT, TransactionType.DEPOSIT, "CASH", null),
                line(EntryDirection.DEBIT, TransactionType.TRANSFER, "100000000025", "Rent")))));

        assertThat(text).contains("Asha Rao", "1000 0000 0017 (Savings)", "1 Dec 2026 to 30 Dec 2026",
                "INR 1,00,000.00", "INR 2,501.00", "1,250.50", "Deposit", "Rent", "To 1000 0000 0025",
                "not a real bank document", "Page 1 of");
        assertThat(text).as("the bank's own account").doesNotContain("CASH");
    }

    @Test
    void manyLinesFillSeveralPagesWithTheColumnTitlesOnEach() throws IOException {
        StatementLine line = line(EntryDirection.DEBIT, TransactionType.TRANSFER, "100000000025", "Rent");
        try (PdfReader reader = new PdfReader(pdf.render(statement(IntStream.range(0, 60)
                .mapToObj(number -> line).toList())))) {
            assertThat(reader.getNumberOfPages()).isGreaterThan(1);
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                assertThat(new PdfTextExtractor(reader).getTextFromPage(page)).contains("Money out", "Page " + page);
            }
        }
    }

    @Test
    void lettersWithoutAPictureInTheFontBecomeQuestionMarks() throws IOException {
        String text = textOf(pdf.render(statement(List.of(
                line(EntryDirection.DEBIT, TransactionType.TRANSFER, null, "Café\nकि 🎉 ₹5")))));
        assertThat(text).contains("Café ?? ? INR 5");
    }

    @Test
    void saysSoWhenNothingHappened() throws IOException {
        assertThat(textOf(pdf.render(statement(List.of())))).contains("No transactions in this period.");
    }

    private static AccountStatement statement(List<StatementLine> lines) {
        return new AccountStatement("Asha Rao", "100000000017", "SAVINGS", LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 30), new BigDecimal("100000.00"), new BigDecimal("2501.00"),
                new BigDecimal("1250.50"), new BigDecimal("101250.50"), lines, JUST_AFTER_MIDNIGHT);
    }

    private static StatementLine line(EntryDirection direction, TransactionType type, String counterparty,
                                      String description) {
        return new StatementLine(UUID.randomUUID(), type, direction, new BigDecimal("1250.50"),
                new BigDecimal("100000.00"), counterparty, description, JUST_AFTER_MIDNIGHT, null);
    }

    private static String textOf(byte[] file) throws IOException {
        try (PdfReader reader = new PdfReader(file)) {
            return new PdfTextExtractor(reader).getTextFromPage(1);
        }
    }
}
