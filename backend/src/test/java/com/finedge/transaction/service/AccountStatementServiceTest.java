package com.finedge.transaction.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.finedge.account.api.OwnAccounts;
import com.finedge.account.api.OwnAccounts.OwnAccount;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.common.error.ApiException;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.transaction.domain.EntryDirection;
import com.finedge.transaction.domain.LedgerEntry;
import com.finedge.transaction.domain.LedgerEntryRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Two cases that are hard to produce with a real ledger. AccountStatementIT shows the normal ones. */
@ExtendWith(MockitoExtension.class)
class AccountStatementServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);

    @Mock
    private OwnAccounts accounts;
    @Mock
    private CustomerDirectory customers;
    @Mock
    private LedgerEntryRepository entries;
    @Mock
    private StatementService statements;
    @Mock
    private BankCalendar calendar;

    private AccountStatementService service;

    @BeforeEach
    void setUp() {
        service = new AccountStatementService(accounts, customers, entries, statements, calendar, Clock.systemUTC());
        when(calendar.realToday()).thenReturn(TODAY);
        when(accounts.of(USER)).thenReturn(List.of(
                new OwnAccount(ACCOUNT, "100000000017", "SAVINGS", false, BigDecimal.TEN)));
        when(customers.findByUserId(USER)).thenReturn(Optional.of(
                new CustomerSummary(UUID.randomUUID(), USER, "Asha Rao", true, null)));
    }

    @Test
    void refusesMoreLinesThanTheServerShouldHold() {
        found(Collections.nCopies(AccountStatementService.MAX_LINES + 1, mock(LedgerEntry.class)));
        assertThatThrownBy(() -> service.create(USER, ACCOUNT, TODAY, TODAY)).isInstanceOf(ApiException.class)
                .hasMessageContaining("Choose a shorter period");
    }

    @Test
    void neverGivesOutAStatementThatDoesNotAddUp() {
        LedgerEntry deposit = mock(LedgerEntry.class);
        when(deposit.getDirection()).thenReturn(EntryDirection.CREDIT);
        when(deposit.getAmount()).thenReturn(new BigDecimal("10.00"));
        when(deposit.getBalanceAfter()).thenReturn(new BigDecimal("11.00"));
        found(List.of(deposit));
        assertThatThrownBy(() -> service.create(USER, ACCOUNT, TODAY, TODAY))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("does not add up");
    }

    private void found(List<LedgerEntry> list) {
        when(entries.findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderById(
                eq(ACCOUNT), any(), any(), any())).thenReturn(list);
    }
}
