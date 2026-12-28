package com.finedge.transaction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.finedge.BankingIT;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Checks the rules that PostgreSQL enforces by itself, by going around the Java code. */
class LedgerIT extends BankingIT {

    private static final String REPORT = "/api/v1/reports/reconciliation";

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void reconciliationPassesAndNoticesATamperedBalance() throws Exception {
        Holder holder = holder("100.00");
        getJson(REPORT, admin()).andExpect(status().isOk())
                .andExpect(jsonPath("$.balanced").value(true))
                .andExpect(jsonPath("$.sumOfAllBalances").value("0.00"));

        changeBalance(holder, "+ 1");
        try {
            getJson(REPORT, admin()).andExpect(jsonPath("$.balanced").value(false))
                    .andExpect(jsonPath("$.mismatches.length()").value(1))
                    .andExpect(jsonPath("$.mismatches[0].accountId").value(holder.accountId()))
                    .andExpect(jsonPath("$.mismatches[0].storedBalance").value("101.00"))
                    .andExpect(jsonPath("$.mismatches[0].ledgerBalance").value("100.00"));
        } finally {
            changeBalance(holder, "- 1");
        }
        getJson(REPORT, holder.authorization()).andExpect(status().isForbidden());
    }

    @Test
    void databaseRefusesToChangeHistory() throws Exception {
        Holder holder = holder("100.00");
        assertThatThrownBy(() -> jdbc.sql("update ledger_entries set amount = 1 where account_id = ?::uuid")
                .param(holder.accountId()).update()).hasMessageContaining("cannot be changed or deleted");
        assertThatThrownBy(() -> jdbc.sql("delete from ledger_entries where account_id = ?::uuid")
                .param(holder.accountId()).update()).hasMessageContaining("cannot be changed or deleted");
    }

    @Test
    void databaseRefusesAnOverdraftAndAnUnbalancedTransaction() throws Exception {
        Holder holder = holder("100.00");
        assertThatThrownBy(() -> changeBalance(holder, "- 101")).hasMessageContaining("ck_bank_accounts_no_overdraft");

        UUID transactionId = UUID.randomUUID();
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            jdbc.sql("""
                    insert into transactions (id, type, initiated_by, idempotency_key, created_at)
                    values (?, 'DEPOSIT', ?::uuid, 'one-sided-entry', now())""")
                    .params(transactionId, holder.employee().id()).update();
            jdbc.sql("""
                    insert into ledger_entries
                        (transaction_id, account_id, direction, amount, balance_after, created_at)
                    values (?, ?::uuid, 'CREDIT', 5, 105, now())""")
                    .params(transactionId, holder.accountId()).update();
        })).hasStackTraceContaining("is not balanced");
        assertThat(jdbc.sql("select count(*) from transactions where id = ?").param(transactionId)
                .query(Long.class).single()).isZero();
    }

    private void changeBalance(Holder holder, String change) {
        jdbc.sql("update bank_accounts set balance = balance " + change + " where id = ?::uuid")
                .param(holder.accountId()).update();
    }
}
