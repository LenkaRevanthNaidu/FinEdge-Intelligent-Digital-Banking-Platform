package com.finedge;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/** Shortcuts for tests that need verified customers with money. Everything goes through the real API. */
public abstract class BankingIT extends AbstractIT {

    public record Holder(String authorization, String customerId, Employee employee, String accountId,
                            String accountNumber) {
    }

    /** Registered, assigned, KYC approved, with a savings account holding this balance. */
    protected Holder holder(String balance) throws Exception {
        String authorization = newCustomer();
        String customerId = customerId(authorization);
        Employee employee = newEmployee();
        assign(customerId, employee.id()).andExpect(status().isOk());
        String submissionId = read(submitKyc(authorization).andExpect(status().isCreated()).andReturn(), "$.id");
        mvc.perform(post("/api/v1/kyc/submissions/" + submissionId + "/approve")
                .header("Authorization", employee.authorization())).andExpect(status().isOk());
        MvcResult account = openAccount(authorization, "SAVINGS").andExpect(status().isCreated()).andReturn();
        Holder holder = new Holder(authorization, customerId, employee, read(account, "$.id"),
                read(account, "$.accountNumber"));
        if (new BigDecimal(balance).signum() > 0) {
            deposit(holder, newKey(), balance).andExpect(status().isCreated());
        }
        return holder;
    }

    protected ResultActions openAccount(String authorization, String type) throws Exception {
        return postJson("/api/v1/accounts", authorization, "{\"type\":\"" + type + "\"}");
    }

    protected ResultActions deposit(Holder to, String key, String amount) throws Exception {
        return money("/api/v1/deposits", to.employee().authorization(), key, """
                {"toAccountNumber":"%s","amount":"%s"}""".formatted(to.accountNumber(), amount));
    }

    /** Like a customer who types the one-time code whenever the bank asks for it. */
    protected ResultActions transfer(Holder from, String toAccountNumber, String key, String amount)
            throws Exception {
        ResultActions first = transfer(from, toAccountNumber, key, amount, null);
        if (!first.andReturn().getResponse().getContentAsString().contains("OTP_REQUIRED")) {
            return first;
        }
        ResultActions sent = sendCode(from, toAccountNumber, key, amount);
        return sent.andReturn().getResponse().getStatus() == 201
                ? transfer(from, toAccountNumber, key, amount, codeIn(sent)) : sent;
    }

    /** One request, with this one-time code or with none. */
    protected ResultActions transfer(Holder from, String toAccountNumber, String key, String amount, String otp)
            throws Exception {
        return money("/api/v1/transfers", from.authorization(), key,
                transferJson(from, toAccountNumber, amount, otp));
    }

    protected ResultActions sendCode(Holder from, String toAccountNumber, String key, String amount)
            throws Exception {
        return money("/api/v1/transfers/otp", from.authorization(), key,
                transferJson(from, toAccountNumber, amount, null));
    }

    protected static String codeIn(ResultActions sent) throws Exception {
        return BankingIT.<String>read(sent.andReturn(), "$.simulatedSms").substring(0, 6);
    }

    private static String transferJson(Holder from, String toAccountNumber, String amount, String otp) {
        return """
                {"fromAccountId":"%s","toAccountNumber":"%s","amount":"%s","description":"Rent","otp":%s}"""
                .formatted(from.accountId(), toAccountNumber, amount, otp == null ? null : '"' + otp + '"');
    }

    protected ResultActions money(String path, String authorization, String key, String json) throws Exception {
        return mvc.perform(post(path).header("Authorization", authorization).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    /** Saved long ago, so that only the amount can make a transfer risky. */
    protected ResultActions addBeneficiary(Holder owner, String accountNumber) throws Exception {
        ResultActions added = addNewBeneficiary(owner, accountNumber);
        jdbc.sql("update beneficiaries set created_at = created_at - interval '2 days' where customer_id = ?::uuid")
                .param(owner.customerId()).update();
        return added;
    }

    protected ResultActions addNewBeneficiary(Holder owner, String accountNumber) throws Exception {
        return postJson("/api/v1/beneficiaries", owner.authorization(), """
                {"accountNumber":"%s","nickname":"Friend"}""".formatted(accountNumber));
    }

    protected ResultActions setAccountStatus(Holder holder, String newStatus) throws Exception {
        return putJson("/api/v1/accounts/" + holder.accountId() + "/status", holder.employee().authorization(),
                "{\"status\":\"" + newStatus + "\",\"reason\":\"Customer asked\"}");
    }

    protected BigDecimal balance(Holder holder) {
        return jdbc.sql("select balance from bank_accounts where id = ?::uuid").param(holder.accountId())
                .query(BigDecimal.class).single();
    }

    protected static String newKey() {
        return UUID.randomUUID().toString();
    }
}
