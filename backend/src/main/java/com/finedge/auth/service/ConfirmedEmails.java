package com.finedge.auth.service;

import com.finedge.auth.domain.EmailChannel;
import com.finedge.auth.domain.User;
import com.finedge.common.mail.MailProperties;
import org.springframework.stereotype.Component;

/** One place for the question whether an address may get mails with today's mail settings. */
@Component
class ConfirmedEmails {

    private final MailProperties mail;

    ConfirmedEmails(MailProperties mail) {
        this.mail = mail;
    }

    /** What a code proves that the current mail server delivers. */
    EmailChannel currentChannel() {
        return mail.testInbox() ? EmailChannel.TEST_INBOX : EmailChannel.MAIL;
    }

    boolean isConfirmed(User user) {
        return user.getEmailConfirmedBy() == EmailChannel.MAIL
                || user.getEmailConfirmedBy() == EmailChannel.TEST_INBOX && mail.testInbox();
    }
}
