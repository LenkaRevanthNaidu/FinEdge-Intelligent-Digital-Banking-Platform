package com.finedge.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.util.Collections;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

class TransferOtpIT extends BankingIT {

    @Test
    void aNewBeneficiaryNeedsACodeForAnyAmount() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addNewBeneficiary(asha, ravi.accountNumber()).andExpect(status().isCreated());
        String key = newKey();
        transfer(asha, ravi.accountNumber(), key, "10.00", null).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("OTP_REQUIRED"));
        // A code that was never sent does not help.
        refused(transfer(asha, ravi.accountNumber(), key, "10.00", "123456"), "OTP_EXPIRED");
        assertThat(balance(asha)).isEqualByComparingTo("100.00");

        String code = codeIn(sendCode(asha, ravi.accountNumber(), key, "10.00").andExpect(status().isCreated()));
        assertThat(balance(asha)).isEqualByComparingTo("100.00");
        transfer(asha, ravi.accountNumber(), key, "10.00", code).andExpect(status().isCreated());
        // The answer got lost and the customer presses again: same receipt, no second payment, no new code.
        transfer(asha, ravi.accountNumber(), key, "10.00", code).andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true));
        refused(sendCode(asha, ravi.accountNumber(), key, "10.00"), "OTP_NOT_NEEDED");
        // The used code does not open another transfer.
        refused(transfer(asha, ravi.accountNumber(), newKey(), "10.00", code), "OTP_EXPIRED");
        assertThat(balance(asha)).isEqualByComparingTo("90.00");
    }

    @Test
    void aKnownBeneficiaryNeedsACodeOnlyForALargeAmount() throws Exception {
        Holder asha = holder("100000.00");
        Holder ravi = holder("0");
        addBeneficiary(asha, ravi.accountNumber());
        transfer(asha, ravi.accountNumber(), newKey(), "24999.99", null).andExpect(status().isCreated());
        refused(transfer(asha, ravi.accountNumber(), newKey(), "25000.00", null), "OTP_REQUIRED");
        refused(sendCode(asha, ravi.accountNumber(), newKey(), "1.00"), "OTP_NOT_NEEDED");

        String current = read(openAccount(asha.authorization(), "CURRENT").andReturn(), "$.accountNumber");
        transfer(asha, current, newKey(), "30000.00", null).andExpect(status().isCreated());
    }

    @Test
    void aCodeWorksOnlyForTheTransferItWasSentFor() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        Holder thief = holder("0");
        addNewBeneficiary(asha, ravi.accountNumber());
        addNewBeneficiary(asha, thief.accountNumber());
        String key = newKey();
        String code = codeIn(sendCode(asha, ravi.accountNumber(), key, "10.00"));
        refused(transfer(asha, ravi.accountNumber(), key, "99.00", code), "OTP_EXPIRED");
        refused(transfer(asha, thief.accountNumber(), key, "10.00", code), "OTP_EXPIRED");
        assertThat(balance(asha)).isEqualByComparingTo("100.00");
        transfer(asha, ravi.accountNumber(), key, "10.00", code).andExpect(status().isCreated());
    }

    @Test
    void threeWrongTriesEndACodeAndANewOneReplacesIt() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addNewBeneficiary(asha, ravi.accountNumber());
        String key = newKey();
        String code = codeIn(sendCode(asha, ravi.accountNumber(), key, "10.00"));

        // Eight guesses at once still get only three tries.
        Callable<String> guess = () -> read(
                transfer(asha, ravi.accountNumber(), key, "10.00", otherThan(code)).andReturn(), "$.code");
        assertThat(inParallel(Collections.nCopies(8, guess))).containsExactlyInAnyOrder("OTP_WRONG", "OTP_WRONG",
                "OTP_WRONG", "OTP_EXPIRED", "OTP_EXPIRED", "OTP_EXPIRED", "OTP_EXPIRED", "OTP_EXPIRED");
        refused(transfer(asha, ravi.accountNumber(), key, "10.00", code), "OTP_EXPIRED");

        String second = codeIn(sendCode(asha, ravi.accountNumber(), key, "10.00"));
        transfer(asha, ravi.accountNumber(), key, "10.00", otherThan(second))
                .andExpect(jsonPath("$.detail").value("Wrong code. Attempts left: 2."));
        transfer(asha, ravi.accountNumber(), key, "10.00", second).andExpect(status().isCreated());
        assertThat(jdbc.sql("select count(*) from audit_logs where action = 'TRANSFER_OTP_WRONG' and actor_user_id ="
                + " (select user_id from customers where id = ?::uuid)").param(asha.customerId())
                .query(Long.class).single()).isEqualTo(4);
    }

    @Test
    void codesExpireAndAreLimited() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        addNewBeneficiary(asha, ravi.accountNumber());
        String key = newKey();
        String code = codeIn(sendCode(asha, ravi.accountNumber(), key, "10.00"));
        jdbc.sql("update transfer_otps set expires_at = now() - interval '1 second' where idempotency_key = ?")
                .param(key).update();
        refused(transfer(asha, ravi.accountNumber(), key, "10.00", code), "OTP_EXPIRED");

        for (int i = 0; i < 4; i++) {
            sendCode(asha, ravi.accountNumber(), newKey(), "10.00").andExpect(status().isCreated());
        }
        sendCode(asha, ravi.accountNumber(), newKey(), "10.00").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("OTP_TOO_MANY"));
    }

    @Test
    void noCodeIsSentForATransferThatCannotWork() throws Exception {
        Holder asha = holder("100.00");
        Holder ravi = holder("0");
        refused(sendCode(asha, ravi.accountNumber(), newKey(), "10.00"), "BENEFICIARY_REQUIRED");
        addNewBeneficiary(asha, ravi.accountNumber());
        refused(sendCode(asha, ravi.accountNumber(), newKey(), "100.01"), "INSUFFICIENT_FUNDS");
        refused(transfer(asha, ravi.accountNumber(), newKey(), "100.01", null), "INSUFFICIENT_FUNDS");
        setAccountStatus(asha, "FROZEN");
        refused(sendCode(asha, ravi.accountNumber(), newKey(), "10.00"), "ACCOUNT_FROZEN");

        // The account belongs to Asha, so to anybody else it does not exist.
        Holder pretending = new Holder(ravi.authorization(), ravi.customerId(), ravi.employee(), asha.accountId(),
                asha.accountNumber());
        sendCode(pretending, ravi.accountNumber(), newKey(), "10.00").andExpect(status().isNotFound());
    }

    private static void refused(ResultActions result, String code) throws Exception {
        result.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value(code));
    }

    private static String otherThan(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }
}
