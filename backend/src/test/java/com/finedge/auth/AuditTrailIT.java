package com.finedge.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.AbstractIT;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class AuditTrailIT extends AbstractIT {

    private static final String AUDIT = "/api/v1/admin/audit";

    @Test
    void showsWhoDidWhatNewestFirst() throws Exception {
        String email = newEmail();
        register(email).andExpect(status().isCreated());
        login(email, "wrong-password-123").andExpect(status().isUnauthorized());
        accessToken(email);

        search("?actor=" + email).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].action",
                        contains("LOGIN_SUCCEEDED", "LOGIN_FAILED", "USER_REGISTERED")))
                .andExpect(jsonPath("$.items[*].actorEmail", everyItem(is(email))))
                .andExpect(jsonPath("$.items[0].entityEmail").value(email));

        search("?size=1&page=1&actor=" + email).andExpect(jsonPath("$.items[*].action", contains("LOGIN_FAILED")))
                .andExpect(jsonPath("$.totalItems").value(3));
    }

    @Test
    void filtersByActionAndByRecord() throws Exception {
        Employee officer = newStaff("LOAN_OFFICER");
        putJson("/api/v1/admin/users/" + officer.id() + "/status", admin(), "{\"status\":\"DISABLED\"}")
                .andExpect(status().isOk());

        String record = "?entityType=USER&entityId=" + officer.id();
        search(record).andExpect(jsonPath("$.items[*].action",
                contains("USER_STATUS_CHANGED", "LOGIN_SUCCEEDED", "STAFF_CREATED")));
        search(record + "&action=USER_STATUS_CHANGED").andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].actorEmail").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.items[0].details.status").value("DISABLED"));
        getJson(AUDIT + "/actions", admin()).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasItems("STAFF_CREATED", "USER_STATUS_CHANGED")));
    }

    /** 18:30 UTC is midnight in India, so the second record belongs to the next Indian day. */
    @Test
    void countsDaysInTheBanksTimeZone() throws Exception {
        String id = UUID.randomUUID().toString();
        for (String moment : new String[] {"2020-03-10T18:29:59Z", "2020-03-10T18:30:00Z"}) {
            jdbc.sql("""
                    insert into audit_logs (action, entity_type, entity_id, created_at)
                    values ('BANK_DAY_CLOSED', 'BANK_DAY', ?, ?::timestamptz)""").params(id, moment).update();
        }
        search("?entityId=" + id + "&from=2020-03-10&to=2020-03-10")
                .andExpect(jsonPath("$.items[*].createdAt", contains("2020-03-10T18:29:59Z")))
                .andExpect(jsonPath("$.items[0].actorEmail").isEmpty());
        search("?entityId=" + id + "&from=2020-03-11")
                .andExpect(jsonPath("$.items[*].createdAt", contains("2020-03-10T18:30:00Z")));
        search("?from=2020-03-11&to=2020-03-10").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));
    }

    @Test
    void saysWhenTheEmailIsUnknown() throws Exception {
        search("?actor=" + newEmail()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void onlyTheAdministratorMayRead() throws Exception {
        mvc.perform(get(AUDIT)).andExpect(status().isUnauthorized());
        for (String authorization : new String[] {newCustomer(), newEmployee().authorization(),
                newStaff("LOAN_OFFICER").authorization(), newStaff("FRAUD_ANALYST").authorization()}) {
            getJson(AUDIT, authorization).andExpect(status().isForbidden());
            getJson(AUDIT + "/actions", authorization).andExpect(status().isForbidden());
        }
    }

    @Test
    void nobodyCanDeleteRecords() throws Exception {
        int answer = mvc.perform(delete(AUDIT).header("Authorization", admin())).andReturn().getResponse().getStatus();
        assertThat(answer).isEqualTo(405);
    }

    private ResultActions search(String query) throws Exception {
        return getJson(AUDIT + query, admin());
    }
}
