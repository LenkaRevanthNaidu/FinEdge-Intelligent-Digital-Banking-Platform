package com.finedge.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class ReversalIT extends BankingIT {

    @Test
    void returnsAWrongTransferWithOppositeEntries() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("0");
        String transferId = pay(asha, ravi, "250.75");
        List<String> before = entriesOf(transferId);

        reverse(transferId, asha.employee(), newKey(), true).andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("250.75"))
                .andExpect(jsonPath("$.remaining").value("0.00"));

        assertThat(balance(asha)).isEqualByComparingTo("1000.00");
        assertThat(balance(ravi)).isEqualByComparingTo("0.00");
        assertThat(entriesOf(transferId)).isEqualTo(before);
        getJson(history(asha), asha.authorization())
                .andExpect(jsonPath("$.items[0].type").value("REVERSAL"))
                .andExpect(jsonPath("$.items[0].direction").value("CREDIT"))
                .andExpect(jsonPath("$.items[1].type").value("TRANSFER"))
                .andExpect(jsonPath("$.items[1].returnedAmount").value("250.75"));
        getJson("/api/v1/reports/reconciliation", admin()).andExpect(jsonPath("$.balanced").value(true));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Money returned"))));
        eventually(() -> getJson("/api/v1/notifications", ravi.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Transfer reversed"))));

        reverse(transferId, asha.employee(), newKey(), true).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ALREADY_REVERSED"));
    }

    @Test
    void takesWhatIsLeftAndTheRestLater() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        Holder shop = holder("0");
        String transferId = pay(asha, ravi, "100.00");
        pay(ravi, shop, "70.00");

        String key = newKey();
        reverse(transferId, asha.employee(), key, true).andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value("30.00")).andExpect(jsonPath("$.remaining").value("70.00"));
        reverse(transferId, asha.employee(), newKey(), true)
                .andExpect(jsonPath("$.code").value("NOTHING_TO_RETURN"));

        deposit(ravi, newKey(), "500.00");
        reverse(transferId, asha.employee(), key, true).andExpect(status().isOk())   // a retry moves nothing
                .andExpect(jsonPath("$.replayed").value(true)).andExpect(jsonPath("$.amount").value("30.00"));
        assertThat(balance(ravi)).isEqualByComparingTo("500.00");
        reverse(transferId, asha.employee(), newKey(), true).andExpect(jsonPath("$.amount").value("70.00"))
                .andExpect(jsonPath("$.returnedInTotal").value("100.00"));
        assertThat(balance(ravi)).isEqualByComparingTo("430.00");
        assertThat(balance(asha)).isEqualByComparingTo("100.00");
    }

    @Test
    void onlyTheSendersEmployeeWithTheReceiversConsent() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        String transferId = pay(asha, ravi, "40.00");

        reverse(transferId, asha.employee(), newKey(), false).andExpect(status().isBadRequest());
        reverse(transferId, ravi.employee(), newKey(), true).andExpect(status().isNotFound());
        money(path(transferId), asha.authorization(), newKey(), body(true)).andExpect(status().isForbidden());
        money(path(transferId), admin(), newKey(), body(true)).andExpect(status().isForbidden());

        String depositId = read(deposit(asha, newKey(), "5.00").andReturn(), "$.transactionId");
        reverse(depositId, asha.employee(), newKey(), true).andExpect(status().isNotFound());
        setAccountStatus(ravi, "FROZEN");
        reverse(transferId, asha.employee(), newKey(), true).andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        assertThat(balance(ravi)).isEqualByComparingTo("40.00");
    }

    @Test
    void parallelReversalsReturnTheMoneyOnce() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("900.00");
        String transferId = pay(asha, ravi, "100.00");

        List<Integer> answers = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(6)) {
            List<Future<Integer>> running = new ArrayList<>();
            for (int count = 0; count < 6; count++) {
                running.add(pool.submit(() -> reverse(transferId, asha.employee(), newKey(), true)
                        .andReturn().getResponse().getStatus()));
            }
            for (Future<Integer> answer : running) {
                answers.add(answer.get());
            }
        }
        assertThat(answers).containsOnlyOnce(201).containsOnly(201, 409);
        assertThat(balance(asha)).isEqualByComparingTo("100.00");
        assertThat(balance(ravi)).isEqualByComparingTo("900.00");
    }

    private String pay(Holder from, Holder to, String amount) throws Exception {
        addBeneficiary(from, to.accountNumber()).andExpect(status().isCreated());
        return read(transfer(from, to.accountNumber(), newKey(), amount).andExpect(status().isCreated()).andReturn(),
                "$.transactionId");
    }

    private ResultActions reverse(String transferId, Employee employee, String key, boolean agreed) throws Exception {
        return money(path(transferId), employee.authorization(), key, body(agreed));
    }

    private static String path(String transferId) {
        return "/api/v1/transfers/" + transferId + "/reversals";
    }

    private static String body(boolean agreed) {
        return "{\"reason\":\"Sent to the wrong person\",\"receiverAgreed\":" + agreed + "}";
    }

    private static String history(Holder holder) {
        return "/api/v1/accounts/" + holder.accountId() + "/transactions";
    }

    private List<String> entriesOf(String transferId) {
        return jdbc.sql("select e::text from ledger_entries e where transaction_id = ?::uuid order by id")
                .param(transferId).query(String.class).list();
    }
}
