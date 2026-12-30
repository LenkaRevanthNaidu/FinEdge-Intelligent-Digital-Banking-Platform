package com.finedge.assistant.service;

import com.finedge.account.api.OwnAccounts;
import com.finedge.account.api.OwnAccounts.OwnAccount;
import com.finedge.common.money.Rupees;
import com.finedge.loan.api.OwnLoans;
import com.finedge.transaction.api.OwnTransactions;
import java.lang.reflect.Type;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.execution.ToolCallResultConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * What the LLM may look up. It only chooses a method. Java runs it for the logged-in customer and writes the answer,
 * and returnDirect sends that answer to the customer and not back to the LLM. Every method only reads.
 */
@Component
class AccountTools {

    private static final int LATEST = 5;

    private final OwnAccounts accounts;
    private final OwnTransactions transactions;
    private final OwnLoans loans;
    private final DateTimeFormatter date;

    AccountTools(OwnAccounts accounts, OwnTransactions transactions, OwnLoans loans,
                 @Value("${finedge.transactions.bank-zone}") ZoneId bankZone) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.loans = loans;
        this.date = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).withZone(bankZone);
    }

    /** The tools of one customer. The id comes from the login, and the LLM has no parameter to choose another. */
    ForCustomer of(UUID userId) {
        return new ForCustomer(userId);
    }

    class ForCustomer {

        private final UUID userId;

        private ForCustomer(UUID userId) {
            this.userId = userId;
        }

        @Tool(name = "my_balance", returnDirect = true, resultConverter = PlainText.class,
                description = "Shows the current balance and status of the customer's own accounts.")
        String balance() {
            return forEachAccount(account -> "%s: %s%s".formatted(name(account), Rupees.format(account.balance()),
                    account.frozen() ? " (frozen)" : ""));
        }

        @Tool(name = "my_latest_transactions", returnDirect = true, resultConverter = PlainText.class,
                description = "Shows the customer's own latest transactions: money received, sent or paid.")
        String latestTransactions() {
            return forEachAccount(account -> name(account) + ", latest transactions:\n" + orElse(
                    transactions.latest(userId, account.id(), LATEST).stream().map(line -> "%s: %s%s, %s".formatted(
                            date.format(line.createdAt()), line.incoming() ? "+" : "-", Rupees.format(line.amount()),
                            words(line.type()))).toList(), "None yet."));
        }

        @Tool(name = "my_next_emi", returnDirect = true, resultConverter = PlainText.class,
                description = "Shows the due date and amount of the next EMI (instalment) of the customer's own loans.")
        String nextEmi() {
            return orElse(loans.nextInstalments(userId).stream().map(next -> "%s loan: %s due on %s%s".formatted(
                    capital(words(next.type())), Rupees.format(next.amount()), date.format(next.dueDate()),
                    next.late() ? " (overdue)" : "")).toList(), "You have no running loan.");
        }

        private String forEachAccount(Function<OwnAccount, String> text) {
            return orElse(accounts.of(userId).stream().map(text).toList(), "You have no account yet.");
        }
    }

    private static String name(OwnAccount account) {
        return "%s account ending %s".formatted(capital(words(account.type())),
                account.accountNumber().substring(account.accountNumber().length() - 4));
    }

    private static String orElse(List<String> lines, String whenEmpty) {
        return lines.isEmpty() ? whenEmpty : lines.stream().collect(Collectors.joining("\n"));
    }

    private static String words(String code) {
        return code.replace('_', ' ').toLowerCase(Locale.ROOT);
    }

    private static String capital(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** Spring AI would turn the text into a JSON string with quotation marks. Public, because Spring AI creates it. */
    public static class PlainText implements ToolCallResultConverter {

        @Override
        public String convert(Object result, Type returnType) {
            return (String) result;
        }
    }
}
