package com.finedge.transaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.finedge.account.api.AccountDirectory;
import com.finedge.account.api.AccountDirectory.AccountRef;
import com.finedge.account.api.AccountPostings;
import com.finedge.common.audit.AuditService;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerDirectory;
import com.finedge.customer.api.CustomerDirectory.CustomerSummary;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.TransferCompleted;
import com.finedge.transaction.domain.Beneficiary;
import com.finedge.transaction.domain.BeneficiaryRepository;
import com.finedge.transaction.domain.LedgerEntryRepository;
import com.finedge.transaction.domain.TransactionType;
import com.finedge.transaction.service.LedgerService.Movement;
import com.finedge.transaction.service.MoneyMovementService.TransferCommand;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * The decisions of a transfer, with everything around the service faked. TransferIT proves the same
 * feature against a real PostgreSQL, including locks and rollback, which mocks cannot prove.
 */
@ExtendWith(MockitoExtension.class)
class MoneyMovementServiceTest {

    private static final Instant NOW = Instant.parse("2026-06-15T10:00:00Z");
    private static final Instant ADDED_AT = NOW.minus(Duration.ofDays(30));
    /** Midnight in India, where the bank's day starts, is 18:30 UTC of the day before. */
    private static final Instant START_OF_BANK_DAY = Instant.parse("2026-06-14T18:30:00Z");
    private static final String KEY = "key-1";

    private final CustomerSummary asha = customer("Asha Rao");
    private final CustomerSummary ravi = customer("Ravi Kumar");
    private final AccountRef from = new AccountRef(UUID.randomUUID(), "100000000001", asha.id());
    private final AccountRef to = new AccountRef(UUID.randomUUID(), "100000000002", ravi.id());

    @Mock
    private LedgerService ledger;
    @Mock
    private TransferOtpService otps;
    @Mock
    private LedgerEntryRepository entries;
    @Mock
    private AccountDirectory accounts;
    @Mock
    private AccountPostings postings;
    @Mock
    private CustomerDirectory customers;
    @Mock
    private BeneficiaryRepository beneficiaries;
    @Mock
    private AuditService audit;
    @Mock
    private EventOutbox outbox;

    private MoneyMovementService service;

    @BeforeEach
    void setUp() {
        TransactionProperties properties = new TransactionProperties(new BigDecimal("100000.00"),
                new BigDecimal("200000.00"), new BigDecimal("1000000.00"), ZoneId.of("Asia/Kolkata"),
                new TransactionProperties.Otp(new BigDecimal("25000.00"), Duration.ofHours(24),
                        Duration.ofMinutes(5), 3, 5, Duration.ofMinutes(15), true));
        service = new MoneyMovementService(ledger, otps, entries, accounts, postings, customers, beneficiaries, audit,
                outbox, properties, Clock.fixed(NOW, ZoneOffset.UTC));

        when(customers.findByUserId(asha.userId())).thenReturn(Optional.of(asha));
        when(accounts.findOwnedBy(from.id(), asha.id())).thenReturn(Optional.of(from));
        when(accounts.findByNumber(to.accountNumber())).thenReturn(Optional.of(to));
    }

    @Test
    void postsTheTransferAndAnnouncesIt() {
        raviIsABeneficiary();
        TransactionReceipt receipt = ledgerAccepts("500.00");

        assertThat(transfer("500.00", null)).isSameAs(receipt);

        ArgumentCaptor<Movement> posted = ArgumentCaptor.forClass(Movement.class);
        verify(ledger).post(posted.capture());
        assertThat(posted.getValue()).isEqualTo(new Movement(TransactionType.TRANSFER, asha.userId(), KEY,
                from.id(), to.id(), new BigDecimal("500.00"), "Rent"));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(outbox).add(eq(TransactionEvents.TOPIC), eq(from.id()), event.capture());
        assertThat(event.getValue()).isInstanceOfSatisfying(TransferCompleted.class, completed -> {
            assertThat(completed.senderUserId()).isEqualTo(asha.userId());
            assertThat(completed.receiverUserId()).isEqualTo(ravi.userId());
            assertThat(completed.amount()).isEqualByComparingTo("500.00");
            assertThat(completed.beneficiaryAddedAt()).isEqualTo(ADDED_AT);
        });
    }

    /** A check made before the lock could be out of date by the time the money moves. */
    @Test
    void locksBothAccountsBeforeCheckingAndPosting() {
        raviIsABeneficiary();
        ledgerAccepts("500.00");

        transfer("500.00", null);

        InOrder order = inOrder(postings, ledger, entries);
        order.verify(postings).lock(List.of(from.id(), to.id()));
        order.verify(ledger).findEarlier(any());
        order.verify(entries).sumTransfersOut(from.id(), START_OF_BANK_DAY);
        order.verify(postings).requireCanMove(from.id(), to.id(), new BigDecimal("500.00"));
        order.verify(ledger).post(any());
    }

    @Test
    void aRepeatedRequestGetsTheFirstReceiptAndMovesNothing() {
        TransactionReceipt first = receipt("500.00", true);
        when(ledger.findEarlier(any())).thenReturn(Optional.of(first));

        assertThat(transfer("500.00", null)).isSameAs(first);

        verify(ledger, never()).post(any());
        verifyNoInteractions(otps, audit, outbox);
    }

    @Test
    void refusesAReceiverWhoIsNotABeneficiary() {
        when(beneficiaries.findByCustomerIdAndAccountId(asha.id(), to.id())).thenReturn(Optional.empty());

        assertRefused("500.00", null, "BENEFICIARY_REQUIRED");
    }

    @Test
    void allowsATransferThatUsesTheDailyLimitExactly() {
        raviIsABeneficiary();
        when(entries.sumTransfersOut(from.id(), START_OF_BANK_DAY)).thenReturn(new BigDecimal("199500.00"));
        ledgerAccepts("500.00");

        transfer("500.00", null);

        verify(ledger).post(any());
    }

    @Test
    void refusesOnePaisaMoreThanTheDailyLimit() {
        raviIsABeneficiary();
        when(entries.sumTransfersOut(from.id(), START_OF_BANK_DAY)).thenReturn(new BigDecimal("199500.00"));

        assertRefused("500.01", null, "DAILY_LIMIT_EXCEEDED");
    }

    @Test
    void asksForACodeBeforeARiskyTransfer() {
        raviIsABeneficiary();
        when(otps.reasonFor(new BigDecimal("25000.00"), ADDED_AT)).thenReturn(Optional.of("the amount is large"));

        assertRefused("25000.00", null, "OTP_REQUIRED");
    }

    @Test
    void aWrongCodeMovesNothing() {
        raviIsABeneficiary();
        when(otps.reasonFor(new BigDecimal("25000.00"), ADDED_AT)).thenReturn(Optional.of("the amount is large"));
        doThrow(new WrongOtpException(2)).when(otps).use(any(), eq("000000"));

        assertRefused("25000.00", "000000", "OTP_WRONG");
    }

    private TransactionReceipt transfer(String amount, String otp) {
        return service.transfer(asha.userId(), KEY,
                new TransferCommand(from.id(), to.accountNumber(), new BigDecimal(amount), "Rent"), otp);
    }

    private void assertRefused(String amount, String otp, String code) {
        assertThatThrownBy(() -> transfer(amount, otp)).hasFieldOrPropertyWithValue("code", code);
        verify(ledger, never()).post(any());
        verifyNoInteractions(audit, outbox);
    }

    private void raviIsABeneficiary() {
        when(beneficiaries.findByCustomerIdAndAccountId(asha.id(), to.id()))
                .thenReturn(Optional.of(new Beneficiary(asha.id(), to.id(), "Ravi", ADDED_AT)));
    }

    private TransactionReceipt ledgerAccepts(String amount) {
        TransactionReceipt receipt = receipt(amount, false);
        when(ledger.post(any())).thenReturn(receipt);
        when(customers.findById(ravi.id())).thenReturn(Optional.of(ravi));
        return receipt;
    }

    private TransactionReceipt receipt(String amount, boolean replayed) {
        return new TransactionReceipt(UUID.randomUUID(), TransactionType.TRANSFER, from.accountNumber(),
                to.accountNumber(), new BigDecimal(amount), "Rent", new BigDecimal("1000.00"), NOW, replayed);
    }

    private static CustomerSummary customer(String name) {
        return new CustomerSummary(UUID.randomUUID(), UUID.randomUUID(), name, true, null);
    }
}
