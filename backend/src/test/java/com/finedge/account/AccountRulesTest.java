package com.finedge.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.finedge.account.api.AccountNumber;
import com.finedge.account.domain.AccountStatus;
import com.finedge.account.domain.AccountType;
import com.finedge.account.domain.BankAccount;
import com.finedge.common.error.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountRulesTest {

    private final BankAccount account = new BankAccount("100000000016", UUID.randomUUID(), AccountType.SAVINGS);

    @Test
    void creditsAndDebitsExactAmounts() {
        account.credit(new BigDecimal("0.10"));
        account.credit(new BigDecimal("0.20"));
        assertThat(account.getBalance()).isEqualByComparingTo("0.30");   // with double this is 0.30000000000000004
        account.debit(new BigDecimal("0.30"));
        assertThat(account.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void neverGoesBelowZero() {
        account.credit(new BigDecimal("50.00"));
        assertThatThrownBy(() -> account.debit(new BigDecimal("50.01")))
                .isInstanceOf(ApiException.class).extracting("code").isEqualTo("INSUFFICIENT_FUNDS");
        assertThat(account.getBalance()).isEqualByComparingTo("50.00");
    }

    @Test
    void frozenAccountMovesNoMoneyInEitherDirection() {
        account.credit(new BigDecimal("50.00"));
        account.changeStatus(AccountStatus.FROZEN);
        assertThatThrownBy(() -> account.debit(BigDecimal.ONE)).extracting("code").isEqualTo("ACCOUNT_FROZEN");
        assertThatThrownBy(() -> account.credit(BigDecimal.ONE)).extracting("code")
                .isEqualTo("ACCOUNT_CANNOT_RECEIVE");
    }

    @Test
    void refusesZeroAndNegativeAmounts() {
        assertThatThrownBy(() -> account.credit(new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void checkDigitCatchesEverySingleWrongDigit() {
        String number = AccountNumber.fromSequence(4711);
        assertThat(number).hasSize(12);
        assertThat(AccountNumber.isValid(number)).isTrue();
        for (int position = 0; position < number.length(); position++) {
            for (char digit = '0'; digit <= '9'; digit++) {
                if (digit != number.charAt(position)) {
                    String typo = number.substring(0, position) + digit + number.substring(position + 1);
                    assertThat(AccountNumber.isValid(typo)).as(typo).isFalse();
                }
            }
        }
    }
}
