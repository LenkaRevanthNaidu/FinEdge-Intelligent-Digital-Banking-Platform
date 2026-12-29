package com.finedge.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class FraudIT extends BankingIT {

    private static final String ALERTS = "/api/v1/fraud/alerts";

    @Test
    void confirmedFraudFreezesTheAccount() throws Exception {
        Holder asha = holder("60000.00");
        Holder ravi = holder("0");
        String alertId = raiseAlert(asha, ravi);
        Employee analyst = newStaff("FRAUD_ANALYST");
        Employee colleague = newStaff("FRAUD_ANALYST");

        act(alertId, "close", analyst, "{\"confirmedFraud\":true,\"notes\":\"x\"}").andExpect(status().isConflict());
        act(alertId, "investigate", analyst, "").andExpect(status().isOk())
                .andExpect(jsonPath("$.riskScore").value(100))
                .andExpect(jsonPath("$.severity").value("HIGH"))
                .andExpect(jsonPath("$.reasons", contains("HIGH_VALUE", "NEW_BENEFICIARY", "EMPTIED_ACCOUNT")));
        act(alertId, "investigate", colleague, "").andExpect(jsonPath("$.code").value("ALERT_ALREADY_TAKEN"));
        act(alertId, "freeze-account", colleague, "").andExpect(jsonPath("$.code").value("NOT_YOUR_INVESTIGATION"));
        act(alertId, "close", analyst, "{\"confirmedFraud\":true,\"notes\":\"Customer did not send it\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED_FRAUD"));

        transfer(asha, ravi.accountNumber(), newKey(), "1.00")
                .andExpect(jsonPath("$.code").value("ACCOUNT_FROZEN"));
        eventually(() -> getJson("/api/v1/notifications", asha.authorization())
                .andExpect(jsonPath("$.items[*].title", hasItem("Unusual transfer")))
                .andExpect(jsonPath("$.items[*].title", hasItem("Account frozen")))
                .andExpect(jsonPath("$.items[*].title", hasItem("Security check finished"))));
    }

    @Test
    void stolenMoneyGoesBackAlthoughBothAccountsAreFrozen() throws Exception {
        Holder asha = holder("60000.00");
        Holder ravi = holder("0");
        String alertId = raiseAlert(asha, ravi);
        Employee analyst = newStaff("FRAUD_ANALYST");
        addNewBeneficiary(ravi, asha.accountNumber());
        transfer(ravi, asha.accountNumber(), newKey(), "9000.00").andExpect(status().isCreated());
        setAccountStatus(ravi, "FROZEN");

        act(alertId, "investigate", analyst, "");
        returnMoney(alertId, analyst, newKey()).andExpect(jsonPath("$.code").value("FRAUD_NOT_CONFIRMED"));
        act(alertId, "close", analyst, "{\"confirmedFraud\":true,\"notes\":\"Stolen\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.returnedAmount").value("0.00"));
        returnMoney(alertId, newStaff("FRAUD_ANALYST"), newKey())
                .andExpect(jsonPath("$.code").value("NOT_YOUR_INVESTIGATION"));

        String key = newKey();
        for (int press = 0; press < 2; press++) {   // the second is a retry after a lost answer
            returnMoney(alertId, analyst, key).andExpect(status().isOk())
                    .andExpect(jsonPath("$.returnedAmount").value("50000.00"));
        }
        assertThat(balance(ravi)).isEqualByComparingTo("0.00");
        assertThat(balance(asha)).isEqualByComparingTo("60000.00");
        assertThat(accountStatus(asha)).isEqualTo("FROZEN");
        returnMoney(alertId, analyst, newKey()).andExpect(jsonPath("$.code").value("NOTHING_TO_RETURN"));
    }

    @Test
    void falseAlarmReleasesOnlyItsOwnFreeze() throws Exception {
        Employee analyst = newStaff("FRAUD_ANALYST");
        String notFraud = "{\"confirmedFraud\":false,\"notes\":\"Customer confirmed it\"}";

        Holder asha = holder("60000.00");
        String first = raiseAlert(asha, holder("0"));
        act(first, "investigate", analyst, "");
        act(first, "freeze-account", analyst, "").andExpect(jsonPath("$.investigation.frozeAccount").value(true));
        assertThat(accountStatus(asha)).isEqualTo("FROZEN");
        act(first, "close", analyst, notFraud).andExpect(jsonPath("$.status").value("FALSE_POSITIVE"));
        assertThat(accountStatus(asha)).isEqualTo("ACTIVE");

        Holder meera = holder("60000.00");
        String second = raiseAlert(meera, holder("0"));
        setAccountStatus(meera, "FROZEN");   // the bank employee, for another reason
        act(second, "investigate", analyst, "");
        act(second, "freeze-account", analyst, "").andExpect(jsonPath("$.investigation.frozeAccount").value(false));
        act(second, "close", analyst, notFraud).andExpect(status().isOk());
        assertThat(accountStatus(meera)).isEqualTo("FROZEN");
    }

    @Test
    void fiveQuickTransfersRaiseAnAlertAndFourDoNot() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        for (int count = 0; count < 5; count++) {
            transfer(asha, ravi.accountNumber(), newKey(), "1.00").andExpect(status().isCreated());
        }
        eventually(() -> assertThat(alertCount(asha)).isEqualTo(1));
        eventually(() -> assertThat(checkedTransfers(asha)).isEqualTo(5));
        assertThat(alertCount(asha)).isEqualTo(1);
    }

    @Test
    void onlyFraudAnalystsSeeAlerts() throws Exception {
        getJson(ALERTS, newCustomer()).andExpect(status().isForbidden());
        getJson(ALERTS, admin()).andExpect(status().isForbidden());
        getJson(ALERTS, newEmployee().authorization()).andExpect(status().isForbidden());
        getJson(ALERTS, newStaff("FRAUD_ANALYST").authorization()).andExpect(status().isOk());
    }

    private String raiseAlert(Holder from, Holder to) throws Exception {
        addNewBeneficiary(from, to.accountNumber()).andExpect(status().isCreated());
        transfer(from, to.accountNumber(), newKey(), "59000.00").andExpect(status().isCreated());
        eventually(() -> assertThat(alertCount(from)).isEqualTo(1));
        return jdbc.sql("select id::text from fraud_alerts where account_id = ?::uuid").param(from.accountId())
                .query(String.class).single();
    }

    private ResultActions returnMoney(String alertId, Employee analyst, String key) throws Exception {
        return money(ALERTS + "/" + alertId + "/return-money", analyst.authorization(), key, "");
    }

    private long alertCount(Holder holder) {
        return jdbc.sql("select count(*) from fraud_alerts where account_id = ?::uuid").param(holder.accountId())
                .query(Long.class).single();
    }

    /** Events of this account that the fraud consumer has finished, apart from the first deposit. */
    private long checkedTransfers(Holder holder) {
        return jdbc.sql("""
                select count(*) from processed_events p join outbox_events o on o.event_id = p.event_id
                where p.consumer = 'finedge-fraud' and o.message_key = ?""").param(holder.accountId())
                .query(Long.class).single();
    }

    private String accountStatus(Holder holder) {
        return jdbc.sql("select status from bank_accounts where id = ?::uuid").param(holder.accountId())
                .query(String.class).single();
    }

    private ResultActions act(String alertId, String action, Employee analyst, String json) throws Exception {
        return postJson(ALERTS + "/" + alertId + "/" + action, analyst.authorization(), json);
    }
}
