package com.finedge.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

class AccountIT extends BankingIT {

    @Test
    void openingAnAccountNeedsVerifiedKyc() throws Exception {
        openAccount(newCustomer(), "SAVINGS").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("KYC_REQUIRED"));
    }

    @Test
    void verifiedCustomerOpensOneAccountOfEachType() throws Exception {
        Holder holder = holder("0");
        openAccount(holder.authorization(), "SAVINGS").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ACCOUNT_ALREADY_OPEN"));
        openAccount(holder.authorization(), "INTERNAL").andExpect(status().isBadRequest());

        Callable<Integer> openCurrent = () -> openAccount(holder.authorization(), "CURRENT")
                .andReturn().getResponse().getStatus();
        assertThat(inParallel(List.of(openCurrent, openCurrent))).containsExactlyInAnyOrder(201, 409);
        getJson("/api/v1/accounts", holder.authorization()).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].balance").value("0.00"));
    }

    @Test
    void onlyTheOwnerAndTheirEmployeeCanSeeAnAccount() throws Exception {
        Holder holder = holder("0");
        String path = "/api/v1/accounts/" + holder.accountId();
        getJson(path, holder.authorization()).andExpect(status().isOk());
        getJson(path, holder.employee().authorization()).andExpect(status().isOk());
        getJson("/api/v1/customers/" + holder.customerId() + "/accounts", holder.employee().authorization())
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(holder.accountId()));

        getJson(path, newCustomer()).andExpect(status().isNotFound());
        getJson(path + "/transactions", newCustomer()).andExpect(status().isNotFound());
        Employee stranger = newEmployee();
        getJson(path, stranger.authorization()).andExpect(status().isNotFound());
        getJson("/api/v1/customers/" + holder.customerId() + "/accounts", stranger.authorization())
                .andExpect(status().isNotFound());
        getJson(path, admin()).andExpect(status().isForbidden());
        getJson("/api/v1/accounts/00000000-0000-0000-0000-000000000001", holder.employee().authorization())
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheAssignedEmployeeCanFreeze() throws Exception {
        Holder holder = holder("0");
        String path = "/api/v1/accounts/" + holder.accountId() + "/status";
        String freeze = "{\"status\":\"FROZEN\",\"reason\":\"Card lost\"}";
        putJson(path, holder.authorization(), freeze).andExpect(status().isForbidden());
        putJson(path, newEmployee().authorization(), freeze).andExpect(status().isNotFound());
        putJson(path, holder.employee().authorization(), "{\"status\":\"FROZEN\"}")
                .andExpect(status().isBadRequest());
        putJson(path, holder.employee().authorization(), freeze).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        assertThat(jdbc.sql("""
                select details->>'reason' from audit_logs
                where action = 'ACCOUNT_STATUS_CHANGED' and entity_id = ?""").param(holder.accountId())
                .query(String.class).single()).isEqualTo("Card lost");
    }
}
