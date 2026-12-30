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

import com.finedge.auth.api.UserEmails;
import com.finedge.common.messaging.EventEnvelope;
import com.finedge.common.messaging.ProcessedEvents;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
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
        lenient().when(composer.compose(any())).thenReturn(List.of(mail("debit", SENDER), mail("credit", RECEIVER)));
        lenient().when(emails.emailOf(SENDER)).thenReturn(Optional.of("Me@Example.com"));
        lenient().when(emails.emailOf(RECEIVER)).thenReturn(Optional.of("stranger@example.com"));
        lenient().when(processed.markFirstTime(anyString(), any())).thenReturn(true);
    }

    @Test
    void theTestInboxTakesEveryMail() {
        notifier(settings(true, "")).handle(EVENT);
        verify(sender).send(eq("Me@Example.com"), any());
        verify(sender).send(eq("stranger@example.com"), any());
    }

    @Test
    void aRealMailServerReachesOnlyAllowedAddresses() {
        notifier(settings(true, "smtp.gmail.com", " me@example.com ")).handle(EVENT);
        verify(sender).send(eq("Me@Example.com"), any());
        verify(sender, never()).send(eq("stranger@example.com"), any());
    }

    @Test
    void anEmptyListOrAWildcardAllowsNobody() {
        notifier(settings(true, "smtp.gmail.com", "")).handle(EVENT);
        notifier(settings(true, "smtp.gmail.com", "*", "*@example.com", "example.com")).handle(EVENT);
        verifyNoInteractions(sender);
    }

    @Test
    void nothingIsSentWhenSwitchedOffOrTooOld() {
        notifier(settings(false, "")).handle(EVENT);
        notifier(settings(true, "")).handle(eventAt(NOW.minus(Duration.ofHours(25))));
        verifyNoInteractions(sender);
    }

    @Test
    void aFailedMailDoesNotStopTheOtherOneAndIsReported() {
        doThrow(new MailSendException("refused")).when(sender).send(eq("Me@Example.com"), any());
        EmailNotifier notifier = notifier(settings(true, ""));
        assertThatThrownBy(() -> notifier.handle(EVENT)).isInstanceOf(MailSendException.class);
        verify(sender).send(eq("stranger@example.com"), any());
    }

    @Test
    void gmailSettingsAloneSendNothingToGmail() {
        MailProperties onlyLogin = new MailProperties(true, "", null, "me@example.com", "abcd efgh\u00a0ijkl", null,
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

    private static MailProperties settings(boolean enabled, String host, String... allowed) {
        return new MailProperties(enabled, host, null, "bank@example.com", "secret", Arrays.asList(allowed),
                Duration.ofHours(24));
    }

    private static EmailMessage mail(String part, UUID userId) {
        return new EmailMessage(part, userId, "Subject", "Intro", Map.of("Amount", "₹1.00"), "Advice");
    }

    private static EventEnvelope eventAt(Instant time) {
        return new EventEnvelope(UUID.randomUUID(), "TransferCompleted", time, null);
    }
}
