package com.finedge.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.finedge.auth.api.UserEmails;
import com.finedge.auth.api.UserEmails.Address;
import com.finedge.common.mail.MailProperties;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.ProcessedEvents;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.support.TransactionOperations;

/** Who gets a mail and who never does. No Kafka, no mail server. */
@ExtendWith(MockitoExtension.class)
class EmailNotifierTest {

    private static final Instant NOW = Instant.parse("2026-12-30T08:00:00Z");
    private static final UUID SENDER = UUID.randomUUID();
    private static final UUID RECEIVER = UUID.randomUUID();
    private static final EventEnvelope EVENT = eventAt(NOW);

    @Mock
    private EmailComposer composer;
    @Mock
    private UserEmails emails;
    @Mock
    private ProcessedEvents processed;
    @Mock
    private EmailSender sender;

    @BeforeEach
    void aTransferBetweenTwoCustomers() {
        lenient().when(composer.compose(any())).thenReturn(List.of(EmailDraft.of(mail("debit", SENDER)),
                EmailDraft.of(mail("credit", RECEIVER))));
        lenient().when(emails.addressOf(SENDER)).thenReturn(Optional.of(new Address("me@bank-customer.in", true)));
        lenient().when(emails.addressOf(RECEIVER)).thenReturn(Optional.of(new Address("stranger@bank-customer.in", false)));
        lenient().when(processed.markFirstTime(anyString(), any())).thenReturn(true);
    }

    @Test
    void theTestInboxTakesEveryMail() {
        notifier(settings(true, "")).handle(EVENT);
        verify(sender).send(eq("me@bank-customer.in"), any());
        verify(sender).send(eq("stranger@bank-customer.in"), any());
    }

    @Test
    void aRealMailServerReachesOnlyConfirmedAddresses() {
        notifier(settings(true, "smtp.gmail.com")).handle(EVENT);
        verify(sender).send(eq("me@bank-customer.in"), any());
        verify(sender, never()).send(eq("stranger@bank-customer.in"), any());
    }

    @Test
    void anUnconfirmedAddressStillGetsItsConfirmationCode() {
        when(composer.compose(EVENT)).thenReturn(List.of(new EmailDraft("confirmation", RECEIVER, false,
                () -> Optional.of(mail("confirmation", RECEIVER)))));
        notifier(settings(true, "smtp.gmail.com")).handle(EVENT);
        verify(sender).send(eq("stranger@bank-customer.in"), any());
    }

    @Test
    void aFraudMailGoesOnlyToTheInboxInTheSettings() {
        when(composer.compose(EVENT)).thenReturn(List.of(EmailDraft.toTheBank(mail("fraud-alert", null))));
        notifier(settings(true, "smtp.gmail.com")).handle(EVENT);
        verifyNoInteractions(sender);
        notifier(settings(true, "smtp.gmail.com", " inbox@bank-customer.in ")).handle(EVENT);
        verify(sender).send(eq("inbox@bank-customer.in"), any());
        verifyNoInteractions(emails);
    }

    @Test
    void addressesForExamplesAndTestsNeverGetRealMail() {
        MailProperties real = settings(true, "smtp.gmail.com");
        assertThat(List.of("a@example.com", "a@Example.ORG", "a@mail.example.net", "a@shop.test", "a@x.invalid",
                "admin@finedge.local")).noneMatch(real::canReach).allMatch(settings(true, "")::canReach);
        assertThat(List.of("a@gmail.com", "a@myexample.com", "a@latest.com", "test@contest.in")).allMatch(real::canReach);
    }

    @Test
    void nothingIsSentWhenSwitchedOffOrTooOld() {
        notifier(settings(false, "")).handle(EVENT);
        notifier(settings(true, "")).handle(eventAt(NOW.minus(Duration.ofHours(25))));
        verifyNoInteractions(sender);
    }

    @Test
    void aFailedMailDoesNotStopTheOtherOneAndIsReported() {
        doThrow(new MailSendException("refused")).when(sender).send(eq("me@bank-customer.in"), any());
        EmailNotifier notifier = notifier(settings(true, ""));
        assertThatThrownBy(() -> notifier.handle(EVENT)).isInstanceOf(MailSendException.class);
        verify(sender).send(eq("stranger@bank-customer.in"), any());
    }

    @Test
    void gmailSettingsAloneSendNothingToGmail() {
        MailProperties onlyLogin = new MailProperties(true, "", null, "me@bank-customer.in", "abcd efgh\u00a0ijkl", "",
                Duration.ofHours(24));
        assertThat(onlyLogin.testInbox()).isTrue();
        assertThat(onlyLogin.port()).isEqualTo(1025);
        assertThat(onlyLogin.password()).isEqualTo("abcdefghijkl");
        assertThat(onlyLogin.toString()).doesNotContain("abcd");
    }

    private EmailNotifier notifier(MailProperties properties) {
        return new EmailNotifier(properties, composer, emails, processed, sender,
                TransactionOperations.withoutTransaction(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MailProperties settings(boolean enabled, String host) {
        return settings(enabled, host, "");
    }

    private static MailProperties settings(boolean enabled, String host, String bankInbox) {
        return new MailProperties(enabled, host, null, "bank@example.com", "secret", bankInbox,
                Duration.ofHours(24));
    }

    private static EmailMessage mail(String part, UUID userId) {
        return new EmailMessage(part, userId, "Subject", "Intro", Map.of("Amount", "₹1.00"), "Advice");
    }

    private static EventEnvelope eventAt(Instant time) {
        return new EventEnvelope(UUID.randomUUID(), "TransferCompleted", time, null);
    }
}
