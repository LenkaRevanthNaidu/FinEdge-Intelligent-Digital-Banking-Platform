package com.finedge.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.ResultActions;

class AccountSummaryIT extends BankingIT {

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void secondReadComesFromRedisAndEveryChangeClearsIt() throws Exception {
        Holder asha = holder("1000.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        summary(asha).andExpect(status().isOk()).andExpect(jsonPath("$.totalBalance").value("1000.00"))
                .andExpect(jsonPath("$.accounts[0].maskedNumber").value("****" + asha.accountNumber().substring(8)));
        summary(ravi).andExpect(jsonPath("$.totalBalance").value("0.00"));

        // Changed behind the application's back, so a fresh read would show it. The cached one does not.
        String sql = "update bank_accounts set balance = balance %s 1 where id = '%s'";
        jdbc.sql(sql.formatted("+", asha.accountId())).update();
        try {
            summary(asha).andExpect(jsonPath("$.totalBalance").value("1000.00"));
        } finally {
            jdbc.sql(sql.formatted("-", asha.accountId())).update();
        }

        transfer(asha, ravi.accountNumber(), newKey(), "250.00").andExpect(status().isCreated());
        summary(asha).andExpect(jsonPath("$.totalBalance").value("750.00"));
        summary(ravi).andExpect(jsonPath("$.totalBalance").value("250.00"));
        setAccountStatus(asha, "FROZEN").andExpect(status().isOk());
        summary(asha).andExpect(jsonPath("$.accounts[0].status").value("FROZEN"));
        openAccount(asha.authorization(), "CURRENT").andExpect(status().isCreated());
        summary(asha).andExpect(jsonPath("$.accounts.length()").value(2));
    }

    /** The cache holds a wrong, high balance. The transfer must still be refused. */
    @Test
    void transfersNeverTrustTheCache() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        summary(asha);
        String key = redis.keys("finedge:*").stream()
                .filter(name -> redis.opsForValue().get(name).contains(asha.accountId())).findFirst().orElseThrow();
        assertThat(redis.getExpire(key)).isBetween(1L, 60L);
        redis.opsForValue().set(key, redis.opsForValue().get(key).replace("100.00", "9999.00"));
        summary(asha).andExpect(jsonPath("$.totalBalance").value("9999.00"));
        transfer(asha, ravi.accountNumber(), newKey(), "500.00")
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));
    }

    private ResultActions summary(Holder holder) throws Exception {
        return getJson("/api/v1/accounts/summary", holder.authorization());
    }
}
