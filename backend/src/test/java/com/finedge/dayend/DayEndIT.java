package com.finedge.dayend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** Every test moves the bank's date forward, so dates are always counted from the current one. The EMI is 10,200.66. */
class DayEndIT extends BankingIT {

    @Test
    void interestGrowsDailyAndIsPaidOnceAtMonthEnd() throws Exception {
        LocalDate monthEnd = YearMonth.from(nextDay()).atEndOfMonth();
        if (nextDay().equals(monthEnd)) {
            close(monthEnd);
            monthEnd = YearMonth.from(nextDay()).atEndOfMonth();
        }
        Holder asha = holder("100000.00");
        Holder frozen = holder("100000.00");
        setAccountStatus(frozen, "FROZEN").andExpect(status().isOk());

        close(monthEnd.minusDays(1));
        assertThat(balance(asha)).isEqualByComparingTo("100000.00");
        close(monthEnd);
        // Paid is the exact sum of the daily amounts, rounded once.
        BigDecimal interest = accrued(asha);
        assertThat(interest).isPositive();
        assertThat(balance(asha)).isEqualByComparingTo(new BigDecimal("100000.00").add(interest));
        assertThat(balance(frozen)).isEqualByComparingTo("100000.00");

        close(monthEnd);   // the repeat pays nothing
        assertThat(balance(asha)).isEqualByComparingTo(new BigDecimal("100000.00").add(interest));
        getJson("/api/v1/accounts/" + asha.accountId() + "/transactions", asha.authorization())
                .andExpect(jsonPath("$.items[0].type").value("INTEREST"));

        setAccountStatus(frozen, "ACTIVE").andExpect(status().isOk());
        close(YearMonth.from(monthEnd).plusMonths(1).atEndOfMonth());
        assertThat(balance(frozen)).isEqualByComparingTo(new BigDecimal("100000.00").add(accrued(frozen)));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Interest received"))));
        booksBalance();
    }

    @Test
    void instalmentIsCollectedOnItsDueDateAndNotBefore() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        LocalDate due = dueDate(loan, 1);
        close(due.minusDays(1));
        assertThat(paid(loan, 1)).isFalse();
        close(due);
        assertThat(paid(loan, 1)).isTrue();
        assertThat(paid(loan, 2)).isFalse();
        assertThat(lateFee(loan, 1)).isZero();
        close(dueDate(loan, 2));
        close(dueDate(loan, 3));   // the borrowed money covers only two of the three
        assertThat(paid(loan, 2)).isTrue();
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.schedule[2].overdue").value(true));

        deposit(asha, newKey(), "5000.00").andExpect(status().isCreated());
        close(nextDay());
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.status").value("CLOSED"));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Loan fully repaid"))));
        booksBalance();
    }

    @Test
    void lateFeeComesOnceAfterTheGraceDaysAndIsPaidWithTheInstalment() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        LocalDate due = dueDate(loan, 1);
        emptyAccount(asha);

        close(due);
        getJson("/api/v1/loans/" + loan, asha.authorization()).andExpect(jsonPath("$.schedule[0].overdue").value(true))
                .andExpect(jsonPath("$.schedule[0].amountDue").value("10200.66"))
                .andExpect(jsonPath("$.schedule[1].overdue").value(false));
        close(due.plusDays(2));
        assertThat(lateFee(loan, 1)).isZero();
        close(due.plusDays(3));
        assertThat(lateFee(loan, 1)).isEqualByComparingTo("204.01");
        close(due.plusDays(10));
        assertThat(lateFee(loan, 1)).isEqualByComparingTo("204.01");
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Instalment overdue")))
                .andExpect(jsonPath("$.items[*].title", hasItem("Late fee charged"))));

        BigDecimal feesBefore = internalBalance(5);
        BigDecimal before = balance(asha);
        deposit(asha, newKey(), "20000.00").andExpect(status().isCreated());
        postJson("/api/v1/loans/" + loan + "/repayments/1/pay", asha.authorization(),
                "{\"fromAccountId\":\"" + asha.accountId() + "\"}").andExpect(status().isOk());
        assertThat(balance(asha)).isEqualByComparingTo(before.add(new BigDecimal("9595.33")));
        assertThat(internalBalance(5)).isEqualByComparingTo(feesBefore.add(new BigDecimal("204.01")));
        booksBalance();
    }

    @Test
    void razorpayOrderFromBeforeTheLateFeeGoesToTheAccount() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        emptyAccount(asha);
        LocalDate due = dueDate(loan, 1);
        String oldOrder = read(online(asha, loan).andExpect(status().isCreated()).andReturn(), "$.razorpayOrderId");
        close(due.plusDays(3));
        BigDecimal before = balance(asha);

        MvcResult second = online(asha, loan).andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountInPaise").value(1040467)).andReturn();
        RAZORPAY.pay(oldOrder, "captured");
        online(asha, loan).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EARLIER_PAYMENT_CREDITED"));
        assertThat(balance(asha)).isEqualByComparingTo(before.add(new BigDecimal("10200.66")));
        assertThat(paid(loan, 1)).isFalse();

        RAZORPAY.pay(read(second, "$.razorpayOrderId"), "captured");
        postJson("/api/v1/payments/orders/" + read(second, "$.paymentOrderId") + "/check", asha.authorization(), "{}")
                .andExpect(jsonPath("$.outcome").value("INSTALMENT_PAID"));
        assertThat(paid(loan, 1)).isTrue();
        booksBalance();
    }

    @Test
    void parallelRunsCloseADayOnce() throws Exception {
        Holder asha = holder("0");
        String loan = loan(asha);
        LocalDate due = dueDate(loan, 1);
        close(due.minusDays(1));
        String admin = admin();
        Callable<Integer> run = () -> closeRequest(due, admin).andReturn().getResponse().getStatus();
        assertThat(inParallel(Collections.nCopies(4, run))).containsOnly(200);
        assertThat(jdbc.sql("""
                select count(*) from transactions where type = 'LOAN_REPAYMENT' and idempotency_key like ?""")
                .param("loan:" + loan + "%").query(Integer.class).single()).isEqualTo(1);
        booksBalance();
    }

    @Test
    void onlyAdminsCloseDaysAndNotTooMany() throws Exception {
        String customer = newCustomer();
        closeRequest(nextDay(), customer).andExpect(status().isForbidden());
        getJson("/api/v1/day-end", customer).andExpect(status().isForbidden());
        closeRequest(nextDay().plusDays(92), admin()).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TOO_MANY_DAYS"));
        postJson("/api/v1/day-end/close", admin(), "{}").andExpect(status().isBadRequest());
    }

    private LocalDate nextDay() throws Exception {
        return LocalDate.parse(read(getJson("/api/v1/day-end", admin()).andExpect(status().isOk()).andReturn(),
                "$.nextDay"));
    }

    private void close(LocalDate lastDay) throws Exception {
        closeRequest(lastDay, admin()).andExpect(status().isOk());
        assertThat(jdbc.sql("select coalesce(sum(failures), 0) from bank_days").query(Integer.class).single()).isZero();
    }

    private ResultActions closeRequest(LocalDate lastDay, String authorization) throws Exception {
        return postJson("/api/v1/day-end/close", authorization, "{\"lastDay\":\"" + lastDay + "\"}");
    }

    private String loan(Holder holder) throws Exception {
        String id = read(postJson("/api/v1/loans", holder.authorization(), """
                {"type":"PERSONAL","amount":"30000","termMonths":3,"monthlyIncome":"50000","accountId":"%s"}"""
                .formatted(holder.accountId())).andExpect(status().isCreated()).andReturn(), "$.id");
        postJson("/api/v1/loans/" + id + "/approve", newStaff("LOAN_OFFICER").authorization(), "")
                .andExpect(status().isOk());
        return id;
    }

    private void emptyAccount(Holder holder) throws Exception {
        Holder friend = holder("0");
        addBeneficiary(holder, friend.accountNumber()).andExpect(status().isCreated());
        transfer(holder, friend.accountNumber(), newKey(), "30000.00").andExpect(status().isCreated());
    }

    private ResultActions online(Holder holder, String loan) throws Exception {
        return postJson("/api/v1/payments/loan-instalments", holder.authorization(),
                "{\"loanId\":\"" + loan + "\",\"instalmentNumber\":1}");
    }

    private LocalDate dueDate(String loan, int number) {
        return line("due_date", loan, number, LocalDate.class);
    }

    private boolean paid(String loan, int number) {
        return line("paid_at is not null", loan, number, Boolean.class);
    }

    private BigDecimal lateFee(String loan, int number) {
        return line("late_fee", loan, number, BigDecimal.class);
    }

    private <T> T line(String column, String loan, int number, Class<T> type) {
        return jdbc.sql("select " + column + " from loan_repayments where loan_id = ?::uuid and instalment_number = ?")
                .params(loan, number).query(type).single();
    }

    /** Calculated here once more from the daily balances. */
    private BigDecimal accrued(Holder holder) {
        return jdbc.sql("""
                select sum(round(closing_balance * 3 / 36500, 6)) from interest_accruals
                where account_id = ?::uuid and transaction_id is not null""")
                .param(holder.accountId()).query(BigDecimal.class).single().setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal internalBalance(int number) {
        return jdbc.sql("select balance from bank_accounts where id = ?::uuid")
                .param("00000000-0000-0000-0000-00000000000" + number).query(BigDecimal.class).single();
    }

    private void booksBalance() throws Exception {
        getJson("/api/v1/reports/reconciliation", admin()).andExpect(jsonPath("$.balanced").value(true));
    }
}
