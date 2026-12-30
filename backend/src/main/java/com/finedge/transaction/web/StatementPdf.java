package com.finedge.transaction.web;

import com.finedge.common.money.Rupees;
import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.service.AccountStatementService.AccountStatement;
import com.finedge.transaction.service.StatementService.StatementLine;
import com.finedge.transaction.service.TransactionProperties;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfPageEventHelper;
import org.openpdf.text.pdf.PdfTemplate;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

/** Draws a statement on A4 pages. It only shows numbers and never calculates one. */
@Component
class StatementPdf {

    private static final Color BRAND = new Color(0x0B7F62);
    private static final Color BRAND_WASH = new Color(0xE4F3EE);
    private static final Color INK = new Color(0x14211E);
    private static final Color INK_SOFT = new Color(0x55645F);
    private static final Color LINE = new Color(0xDDE4E0);
    private static final float MARGIN = 40;

    /** Every PDF reader has these two, so the file stays small. They have no ₹ sign, so it says INR. */
    private final BaseFont regular = load(BaseFont.HELVETICA);
    private final BaseFont bold = load(BaseFont.HELVETICA_BOLD);
    private final Font normal = new Font(regular, 9, Font.NORMAL, INK);
    private final Font small = new Font(regular, 8, Font.NORMAL, INK_SOFT);
    private final Font strong = new Font(bold, 9, Font.NORMAL, INK);
    private final Font tableHead = new Font(bold, 9, Font.NORMAL, Color.WHITE);

    private final DateTimeFormatter day = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private final DateTimeFormatter time;
    private final ZoneId bankZone;

    StatementPdf(TransactionProperties properties) {
        this.bankZone = properties.bankZone();
        this.time = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a z", Locale.ENGLISH).withZone(bankZone);
    }

    byte[] render(AccountStatement statement) {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        try (Document document = new Document(PageSize.A4, MARGIN, MARGIN, MARGIN, 60)) {
            PdfWriter.getInstance(document, file).setPageEvent(new PageNumbers());
            document.addTitle("FinEdge account statement");
            document.open();
            document.add(new Paragraph("FinEdge", new Font(bold, 20, Font.NORMAL, BRAND)));
            document.add(new Paragraph("Account statement", new Font(bold, 13, Font.NORMAL, INK)));
            document.add(accountDetails(statement));
            document.add(summary(statement));
            document.add(statement.lines().isEmpty()
                    ? spaced(new Paragraph("No transactions in this period.", normal)) : transactions(statement));
        }
        return file.toByteArray();
    }

    private PdfPTable accountDetails(AccountStatement statement) {
        PdfPTable table = table(1, 3);
        detail(table, "Name", statement.holderName());
        detail(table, "Account", "%s (%s)".formatted(grouped(statement.accountNumber()),
                words(statement.accountType())));
        detail(table, "Period", "%s to %s".formatted(day.format(statement.from()), day.format(statement.to())));
        detail(table, "Created", time.format(statement.createdAt()));
        return table;
    }

    private void detail(PdfPTable table, String name, String value) {
        table.addCell(plain(name, small));
        table.addCell(plain(value, strong));
    }

    private PdfPTable summary(AccountStatement statement) {
        PdfPTable table = table(1, 1, 1, 1);
        total(table, "Opening balance", statement.opening());
        total(table, "Money in", statement.moneyIn());
        total(table, "Money out", statement.moneyOut());
        total(table, "Closing balance", statement.closing());
        return table;
    }

    private void total(PdfPTable table, String name, BigDecimal amount) {
        PdfPCell cell = new PdfPCell();
        cell.setBorder(Rectangle.NO_BORDER);
        cell.addElement(new Paragraph(name, small));
        cell.addElement(new Paragraph("INR " + Rupees.exact(amount), new Font(bold, 11, Font.NORMAL, INK)));
        cell.setBackgroundColor(BRAND_WASH);
        cell.setPadding(8);
        table.addCell(cell);
    }

    private PdfPTable transactions(AccountStatement statement) {
        PdfPTable table = table(1.3f, 3.6f, 1.5f, 1.5f, 1.6f);
        table.setHeaderRows(1);   // printed again on every page
        for (String title : new String[] {"Date", "Details", "Money out", "Money in", "Balance"}) {
            PdfPCell cell = row(new Phrase(title, tableHead), !title.equals("Date") && !title.equals("Details"));
            cell.setBackgroundColor(BRAND);
            table.addCell(cell);
        }
        for (StatementLine line : statement.lines()) {
            boolean credit = line.direction() == EntryDirection.CREDIT;
            String amount = Rupees.exact(line.amount());
            table.addCell(row(new Phrase(day.format(line.createdAt().atZone(bankZone)), normal), false));
            table.addCell(row(details(line), false));
            table.addCell(row(new Phrase(credit ? "" : amount, normal), true));
            table.addCell(row(new Phrase(credit ? amount : "", normal), true));
            table.addCell(row(new Phrase(Rupees.exact(line.balanceAfter()), normal), true));
        }
        return table;
    }

    /** The bank's own accounts have names instead of numbers, so only a customer's number is shown. */
    private Phrase details(StatementLine line) {
        String type = words(line.type().name());
        String title = line.description() == null ? type : line.description();
        Phrase phrase = new Phrase(printable(title), normal);
        if (line.counterparty() != null && line.counterparty().matches("\\d+")) {
            String side = line.direction() == EntryDirection.CREDIT ? "From " : "To ";
            phrase.add(new Phrase("\n" + side + grouped(line.counterparty()), small));
        } else if (line.description() != null) {
            phrase.add(new Phrase("\n" + type, small));
        }
        return phrase;
    }

    /** Customers type names and descriptions. A letter the font does not have would silently disappear. */
    private String printable(String text) {
        StringBuilder result = new StringBuilder();
        text.replace("₹", "INR ").codePoints().map(letter -> Character.isWhitespace(letter) ? ' ' : letter)
                .forEach(letter -> result.appendCodePoint(regular.charExists(letter) ? letter : '?'));
        return result.toString();
    }

    private PdfPCell plain(String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(printable(text), font));
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(3);
        return cell;
    }

    private static PdfPCell row(Phrase content, boolean number) {
        PdfPCell cell = new PdfPCell(content);
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(LINE);
        cell.setPadding(6);
        cell.setLeading(0, 1.3f);   // line height, as a multiple of the letter size
        cell.setHorizontalAlignment(number ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return cell;
    }

    private static PdfPTable table(float... widths) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setSpacingBefore(14);
        return table;
    }

    private static Paragraph spaced(Paragraph paragraph) {
        paragraph.setSpacingBefore(18);
        return paragraph;
    }

    private static String grouped(String accountNumber) {
        return accountNumber.replaceAll("(\\d{4})(?=\\d)", "$1 ");
    }

    /** LOAN_REPAYMENT becomes "Loan repayment". */
    private static String words(String code) {
        String words = code.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static BaseFont load(String name) {
        try {
            return BaseFont.createFont(name, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** "Page 1 of 3": the 3 is known only at the end, so every page gets an empty box that is filled last. */
    private final class PageNumbers extends PdfPageEventHelper {

        private PdfTemplate pageCount;

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            pageCount = writer.getDirectContent().createTemplate(30, 12);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            String page = "Page " + writer.getPageNumber() + " of ";
            float right = document.right() - 14;
            PdfContentByte canvas = writer.getDirectContent();
            write(canvas, "Simulated bank for a portfolio. This is not a real bank document.", document.left(), 32);
            write(canvas, page, right - regular.getWidthPoint(page, 8), 32);
            canvas.addTemplate(pageCount, right, 32);
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            write(pageCount, String.valueOf(writer.getPageNumber() - 1), 0, 0);
        }

        private void write(PdfContentByte canvas, String text, float x, float y) {
            canvas.beginText();
            canvas.setFontAndSize(regular, 8);
            canvas.setColorFill(INK_SOFT);
            canvas.setTextMatrix(x, y);
            canvas.showText(text);
            canvas.endText();
        }
    }
}
