package com.finedge.auth.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.finedge.auth.domain.EmailChannel;
import com.finedge.auth.domain.Role;
import com.finedge.auth.domain.User;
import com.finedge.common.mail.MailProperties;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** After switching from the test inbox to Gmail, no stranger may get mail because of an old demo. */
class ConfirmedEmailsTest {

    @Test
    void onlyACodeThroughARealMailServerAllowsRealMail() {
        ConfirmedEmails testInbox = with("");
        ConfirmedEmails gmail = with("smtp.gmail.com");
        assertThat(gmail.isConfirmed(user(EmailChannel.MAIL))).isTrue();
        assertThat(gmail.isConfirmed(user(EmailChannel.TEST_INBOX))).isFalse();
        assertThat(gmail.isConfirmed(user(EmailChannel.SCREEN))).isFalse();
        assertThat(gmail.isConfirmed(user(null))).isFalse();
        assertThat(testInbox.isConfirmed(user(EmailChannel.MAIL))).isTrue();
        assertThat(testInbox.isConfirmed(user(EmailChannel.TEST_INBOX))).isTrue();
        assertThat(testInbox.isConfirmed(user(EmailChannel.SCREEN))).isFalse();
        assertThat(gmail.currentChannel()).isEqualTo(EmailChannel.MAIL);
        assertThat(testInbox.currentChannel()).isEqualTo(EmailChannel.TEST_INBOX);
    }

    private static ConfirmedEmails with(String host) {
        return new ConfirmedEmails(new MailProperties(true, host, null, "bank@bank-customer.in", "secret", "",
                Duration.ofHours(24)));
    }

    private static User user(EmailChannel confirmedBy) {
        User user = new User("asha@bank-customer.in", "hash", Mockito.mock(Role.class));
        if (confirmedBy != null) {
            user.confirmEmail(confirmedBy, Instant.EPOCH);
        }
        return user;
    }
}
