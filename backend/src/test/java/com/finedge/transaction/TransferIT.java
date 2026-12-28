package com.finedge.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

class TransferIT extends BankingIT {

    @Test
    void movesMoneyAndShowsItInBothHistories() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.holderName").value("A*** R***"));

        transfer(asha, ravi.accountNumber(), newKey(), "250.75").andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("250.75"))
                .andExpect(jsonPath("$.balanceAfter").value("749.25"))
                .andExpect(jsonPath("$.toAccountNumber").value(ravi.accountNumber()));

        assertThat(balance(asha)).isEqualByComparingTo("749.25");
        assertThat(balance(ravi)).isEqualByComparingTo("250.75");
        getJson("/api/v1/accounts/" + asha.accountId() + "/transactions", asha.authorization())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].direction").value("DEBIT"))
                .andExpect(jsonPath("$.items[0].counterparty").value(ravi.accountNumber()))
                .andExpect(jsonPath("$.items[0].description").value("Rent"))
                .andExpect(jsonPath("$.items[1].type").value("DEPOSIT"));
        getJson("/api/v1/accounts/" + ravi.accountId() + "/transactions", ravi.employee().authorization())
                .andExpect(jsonPath("$.items[0].direction").value("CREDIT"))
                .andExpect(jsonPath("$.items[0].balanceAfter").value("250.75"));
        getJson("/api/v1/accounts/" + asha.accountId() + "/transactions?to=2020-01-01", asha.authorization())
                .andExpect(jsonPath("$.totalItems").value(0));
        getJson("/api/v1/accounts/" + asha.accountId() + "/transactions?from=2020-01-02&to=2020-01-01",
                asha.authorization()).andExpect(status().isBadRequest());
    }

    @Test
    void paysOnlySavedBeneficiariesOrOwnAccounts() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        transfer(asha, ravi.accountNumber(), newKey(), "10.00").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BENEFICIARY_REQUIRED"));
        transfer(asha, "999999999999", newKey(), "10.00").andExpect(jsonPath("$.code").value("BENEFICIARY_REQUIRED"));
        transfer(asha, asha.accountNumber(), newKey(), "10.00").andExpect(jsonPath("$.code").value("SAME_ACCOUNT"));

        String current = read(openAccount(asha.authorization(), "CURRENT").andReturn(), "$.accountNumber");
        transfer(asha, current, newKey(), "10.00").andExpect(status().isCreated());
        assertThat(balance(asha)).isEqualByComparingTo("90.00");
    }

    @Test
    void beneficiariesBelongToOneCustomer() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        String id = read(addBeneficiary(asha, ravi.accountNumber()).andReturn(), "$.id");
        addBeneficiary(asha, ravi.accountNumber()).andExpect(status().isConflict());
        addBeneficiary(asha, asha.accountNumber()).andExpect(jsonPath("$.code").value("OWN_ACCOUNT"));
        addBeneficiary(asha, "123456789012").andExpect(jsonPath("$.code").value("INVALID_ACCOUNT_NUMBER"));
        getJson("/api/v1/beneficiaries", ravi.authorization()).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(delete("/api/v1/beneficiaries/" + id).header("Authorization", ravi.authorization()))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/beneficiaries/" + id).header("Authorization", asha.authorization()))
                .andExpect(status().isNoContent());
        transfer(asha, ravi.accountNumber(), newKey(), "10.00")
                .andExpect(jsonPath("$.code").value("BENEFICIARY_REQUIRED"));
    }

    @Test
    void cannotSpendFromSomeoneElsesAccount() throws Exception {
        Holder victim = holder("500.00");
        Holder thief = holder("0");
        Holder pretending = new Holder(thief.authorization(), thief.customerId(), thief.employee(),
                victim.accountId(), victim.accountNumber());
        transfer(pretending, thief.accountNumber(), newKey(), "100.00").andExpect(status().isNotFound());

        // Customers cannot deposit, and employees can deposit only for customers assigned to them.
        String deposit = """
                {"toAccountNumber":"%s","amount":"5.00"}""".formatted(victim.accountNumber());
        money("/api/v1/deposits", victim.authorization(), newKey(), deposit).andExpect(status().isForbidden());
        money("/api/v1/deposits", thief.employee().authorization(), newKey(), deposit)
                .andExpect(status().isNotFound());
        assertThat(balance(victim)).isEqualByComparingTo("500.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-5.00", "1.001", "abc", ""})
    void refusesInvalidAmounts(String amount) throws Exception {
        Holder asha = holder("0");
        transfer(asha, asha.accountNumber(), newKey(), amount).andExpect(status().isBadRequest());
    }

    @Test
    void refusesMoreThanTheBalanceAndLeavesNothingBehind() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        String key = newKey();
        transfer(asha, ravi.accountNumber(), key, "100.01").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
        assertThat(balance(asha)).isEqualByComparingTo("100.00");
        assertThat(transactionsWithKey(key)).isZero();
        transfer(asha, ravi.accountNumber(), key, "100.00").andExpect(status().isCreated());
    }

    @Test
    void enforcesTransferAndDailyLimits() throws Exception {
        Holder asha = holder("500000.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        transfer(asha, ravi.accountNumber(), newKey(), "100000.01")
                .andExpect(jsonPath("$.code").value("TRANSFER_LIMIT_EXCEEDED"));
        transfer(asha, ravi.accountNumber(), newKey(), "100000.00").andExpect(status().isCreated());

        // 100,000 is left today. Two parallel transfers of 60,000 must not both fit.
        Callable<Integer> send = () -> transfer(asha, ravi.accountNumber(), newKey(), "60000.00")
                .andReturn().getResponse().getStatus();
        assertThat(inParallel(List.of(send, send))).containsExactlyInAnyOrder(201, 422);
        transfer(asha, ravi.accountNumber(), newKey(), "40000.01")
                .andExpect(jsonPath("$.code").value("DAILY_LIMIT_EXCEEDED"));
        deposit(asha, newKey(), "1000000.01").andExpect(jsonPath("$.code").value("DEPOSIT_LIMIT_EXCEEDED"));
    }

    @Test
    void frozenAccountsNeitherSendNorReceive() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("100.00");
        addBeneficiary(asha, ravi.accountNumber());
        addBeneficiary(ravi, asha.accountNumber());
        setAccountStatus(asha, "FROZEN").andExpect(status().isOk());
        transfer(asha, ravi.accountNumber(), newKey(), "1.00").andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        transfer(ravi, asha.accountNumber(), newKey(), "1.00")
                .andExpect(jsonPath("$.code").value("ACCOUNT_CANNOT_RECEIVE"));
        assertThat(balance(ravi)).isEqualByComparingTo("100.00");
        setAccountStatus(asha, "ACTIVE").andExpect(status().isOk());
        transfer(asha, ravi.accountNumber(), newKey(), "1.00").andExpect(status().isCreated());
    }

    @Test
    void repeatingARequestPaysOnce() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        String key = newKey();
        MvcResult first = transfer(asha, ravi.accountNumber(), key, "30.00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.replayed").value(false)).andReturn();
        transfer(asha, ravi.accountNumber(), newKey(), "5.00");

        // Same answer as the first time, including the balance of that moment, even if now frozen.
        setAccountStatus(asha, "FROZEN");
        transfer(asha, ravi.accountNumber(), key, "30").andExpect(status().isOk())
                .andExpect(jsonPath("$.transactionId").value((String) read(first, "$.transactionId")))
                .andExpect(jsonPath("$.balanceAfter").value("70.00"))
                .andExpect(jsonPath("$.replayed").value(true));
        transfer(asha, ravi.accountNumber(), key, "31.00").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(balance(asha)).isEqualByComparingTo("65.00");
        postJson("/api/v1/transfers", asha.authorization(), "{}").andExpect(status().isBadRequest());
    }

    @Test
    void parallelCopiesOfOneRequestPayOnce() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        String key = newKey();
        Callable<Integer> send = () -> transfer(asha, ravi.accountNumber(), key, "10.00")
                .andReturn().getResponse().getStatus();
        assertThat(inParallel(Collections.nCopies(8, send)))
                .containsExactlyInAnyOrder(201, 200, 200, 200, 200, 200, 200, 200);
        assertThat(balance(asha)).isEqualByComparingTo("90.00");
        assertThat(transactionsWithKey(key)).isOne();
    }

    @Test
    void parallelSpendingCannotOverdraw() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        Callable<Integer> send = () -> transfer(asha, ravi.accountNumber(), newKey(), "30.00")
                .andReturn().getResponse().getStatus();
        assertThat(inParallel(Collections.nCopies(8, send)))
                .containsExactlyInAnyOrder(201, 201, 201, 422, 422, 422, 422, 422);
        assertThat(balance(asha)).isEqualByComparingTo("10.00");
        assertThat(balance(ravi)).isEqualByComparingTo("90.00");
    }

    /** Without the fixed lock order this deadlocks: each side holds one row and waits for the other. */
    @Test
    void transfersInBothDirectionsAtOnceAllFinishAndKeepTheTotal() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("1000.00");
        addBeneficiary(asha, ravi.accountNumber());
        addBeneficiary(ravi, asha.accountNumber());
        List<Callable<Integer>> requests = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            requests.add(() -> transfer(asha, ravi.accountNumber(), newKey(), "7.00")
                    .andReturn().getResponse().getStatus());
            requests.add(() -> transfer(ravi, asha.accountNumber(), newKey(), "3.00")
                    .andReturn().getResponse().getStatus());
        }
        assertThat(inParallel(requests)).containsOnly(201);
        assertThat(balance(asha)).isEqualByComparingTo("920.00");
        assertThat(balance(ravi)).isEqualByComparingTo("1080.00");
        assertThat(balance(asha).add(balance(ravi))).isEqualByComparingTo(new BigDecimal("2000.00"));
    }

    private long transactionsWithKey(String key) {
        return jdbc.sql("select count(*) from transactions where idempotency_key = ?").param(key)
                .query(Long.class).single();
    }
}
