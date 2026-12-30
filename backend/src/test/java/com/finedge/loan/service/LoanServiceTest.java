package com.finedge.loan.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.common.audit.AuditService;
import com.finedge.common.calendar.BankCalendar;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.loan.api.LoanEvents;
import com.finedge.loan.api.LoanEvents.LoanApproved;
import com.finedge.loan.domain.LoanApplication;
import com.finedge.loan.domain.LoanApplicationRepository;
import com.finedge.loan.domain.LoanStatus;
import com.finedge.loan.domain.LoanType;
import com.finedge.loan.service.LoanProperties.LateFee;
import com.finedge.loan.service.LoanProperties.Product;
import com.finedge.loan.service.LoanService.ApplyCommand;
import com.finedge.transaction.api.LoanPostings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

/**
 * The decisions around a loan, with everything around the service faked. LoanIT proves the same feature
 * against a real PostgreSQL. The numbers: Rs 100,000 for 12 months at 12% is Rs 8,884.88 a month.
 */
@ExtendWith(MockitoExtension.class)
class LoanServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-15T10:00:00Z");
    private static final UUID LOAN_ID = UUID.randomUUID();
    private static final UUID OFFICER_ID = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();
    private static final BigDecimal AMOUNT = new BigDecimal("100000.00");

    private final CustomerSummary asha = customer(true);

    @Mock
    private LoanApplicationRepository loans;
    @Mock
    private CustomerDirectory customers;
    @Mock
    private AccountDirectory accounts;
    @Mock
    private LoanPostings postings;
    @Mock
    private AuditService audit;
    @Mock
    private EventOutbox outbox;
    @Mock
    private LoanPayments payments;
    @Mock
    private BankCalendar calendar;

    private LoanService service;

    @BeforeEach
    void setUp() {
        Product product = new Product(new BigDecimal("12.00"), new BigDecimal("1000000.00"), 60);
        LoanProperties properties = new LoanProperties(new BigDecimal("10000.00"), new BigDecimal("0.50"),
                new LateFee(new BigDecimal("2.00"), 3),
                Map.of(LoanType.PERSONAL, product, LoanType.EDUCATION, product, LoanType.HOME, product));
        service = new LoanService(loans, customers, accounts, postings, audit, outbox, properties, payments, calendar,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void withoutKycNothingIsEvenLookedUp() {
        CustomerSummary unverified = customer(false);
        when(customers.findByUserId(unverified.userId())).thenReturn(Optional.of(unverified));

        assertThatThrownBy(() -> service.apply(unverified.userId(), application("50000.00")))
                .hasFieldOrPropertyWithValue("code", "KYC_REQUIRED");
        verifyNoInteractions(loans, audit);
    }

    /** Half of 30,000 is 15,000. The new loan alone would fit, but not beside 6,115.13 of older instalments. */
    @Test
    void olderLoansCountWhenCheckingTheIncome() {
        ashaMayApply();
        when(loans.sumActiveInstalments(asha.id())).thenReturn(new BigDecimal("6115.13"));

        assertThatThrownBy(() -> service.apply(asha.userId(), application("30000.00")))
                .hasFieldOrPropertyWithValue("code", "NOT_ELIGIBLE");
        verify(loans, never()).saveAndFlush(any());
    }

    @Test
    void instalmentsMayUseTheAllowedIncomeExactly() {
        ashaMayApply();
        when(loans.sumActiveInstalments(asha.id())).thenReturn(new BigDecimal("6115.12"));

        LoanApplication saved = service.apply(asha.userId(), application("30000.00"));

        assertThat(saved.getMonthlyInstalment()).isEqualByComparingTo("8884.88");
        verify(loans).saveAndFlush(saved);
    }

    /** Hard to hit with a real database, because two requests must pass the first check at the same moment. */
    @Test
    void theDatabaseStopsASecondApplicationThatPassedTheFirstCheck() {
        ashaMayApply();
        when(loans.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("one pending loan"));

        assertThatThrownBy(() -> service.apply(asha.userId(), application("50000.00")))
                .hasFieldOrPropertyWithValue("code", "LOAN_ALREADY_PENDING");
        verifyNoInteractions(audit);
    }

    @Test
    void approvingPaysTheLoanOutAndAnnouncesIt() {
        LoanApplication loan = pendingLoan();
        when(customers.findById(asha.id())).thenReturn(Optional.of(asha));

        LoanView view = service.approve(OFFICER_ID, LOAN_ID);

        assertThat(view.status()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(view.schedule()).hasSize(12);
        verify(postings).payOut(LOAN_ID, OFFICER_ID, ACCOUNT_ID, AMOUNT);
        verify(outbox).add(LoanEvents.TOPIC, LOAN_ID, new LoanApproved(LOAN_ID, asha.userId(), AMOUNT,
                loan.getMonthlyInstalment(), 12));
    }

    @Test
    void approvingTwicePaysOutOnce() {
        pendingLoan();
        when(customers.findById(asha.id())).thenReturn(Optional.of(asha));
        service.approve(OFFICER_ID, LOAN_ID);

        assertThatThrownBy(() -> service.approve(OFFICER_ID, LOAN_ID))
                .hasFieldOrPropertyWithValue("code", "LOAN_ALREADY_DECIDED");
        verify(postings, times(1)).payOut(any(), any(), any(), any());
    }

    @Test
    void aFailedPayOutIsNotAnnounced() {
        pendingLoan();
        when(postings.payOut(any(), any(), any(), any()))
                .thenThrow(new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNT_FROZEN", "Frozen."));

        assertThatThrownBy(() -> service.approve(OFFICER_ID, LOAN_ID))
                .hasFieldOrPropertyWithValue("code", "ACCOUNT_FROZEN");
        verifyNoInteractions(audit, outbox);
    }

    @Test
    void payingAPaidInstalmentAgainCollectsNothing() {
        LoanApplication loan = pendingLoan();
        when(customers.findById(asha.id())).thenReturn(Optional.of(asha));
        service.approve(OFFICER_ID, LOAN_ID);
        loan.recordPayment(loan.instalmentToPay(1), UUID.randomUUID(), NOW);
        when(customers.findByUserId(asha.userId())).thenReturn(Optional.of(asha));
        when(loans.lockOwn(LOAN_ID, asha.id())).thenReturn(Optional.of(loan));

        service.payInstalment(asha.userId(), LOAN_ID, 1, ACCOUNT_ID);

        verify(postings, never()).collect(any(), any());
        verifyNoInteractions(payments);
    }

    private void ashaMayApply() {
        when(customers.findByUserId(asha.userId())).thenReturn(Optional.of(asha));
        when(accounts.findOwnedBy(ACCOUNT_ID, asha.id()))
                .thenReturn(Optional.of(new AccountRef(ACCOUNT_ID, "100000000001", asha.id())));
    }

    private LoanApplication pendingLoan() {
        LoanApplication loan = new LoanApplication(asha.id(), ACCOUNT_ID, LoanType.PERSONAL, AMOUNT, 12,
                new BigDecimal("12.00"), new BigDecimal("50000.00"), NOW);
        when(loans.lock(LOAN_ID)).thenReturn(Optional.of(loan));
        when(calendar.today()).thenReturn(LocalDate.of(2026, 6, 15));
        return loan;
    }

    private static ApplyCommand application(String monthlyIncome) {
        return new ApplyCommand(LoanType.PERSONAL, AMOUNT, 12, new BigDecimal(monthlyIncome), ACCOUNT_ID);
    }

    private static CustomerSummary customer(boolean kycVerified) {
        return new CustomerSummary(UUID.randomUUID(), UUID.randomUUID(), "Asha Rao", kycVerified, null);
    }
}
