package com.finedge.notification.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/** Hands one mail to the mail server with SMTP. */
@Component
class EmailSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

    private final JavaMailSenderImpl server = new JavaMailSenderImpl();
    private final String from;

    EmailSender(MailProperties properties) {
        boolean real = !properties.testInbox();
        server.setHost(properties.host());
        server.setPort(properties.port());
        server.setDefaultEncoding(StandardCharsets.UTF_8.name());
        Properties smtp = server.getJavaMailProperties();
        smtp.put("mail.smtp.connectiontimeout", "5000");   // the default is to wait for ever
        smtp.put("mail.smtp.timeout", "10000");
        smtp.put("mail.smtp.writetimeout", "10000");
        if (real) {
            server.setUsername(properties.username());
            server.setPassword(properties.password());
            smtp.put("mail.smtp.auth", "true");
            smtp.put("mail.smtp.starttls.enable", "true");
            smtp.put("mail.smtp.starttls.required", "true");   // never send the password unencrypted
            smtp.put("mail.smtp.ssl.checkserveridentity", "true");
        }
        this.from = real ? properties.username() : "no-reply@finedge.example";
        report(properties);
    }

    void send(String address, EmailMessage message) {
        MimeMessage mail = server.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(mail, true);
            helper.setFrom(from, "FinEdge (simulation)");
            helper.setTo(address);
            helper.setSubject(message.subject());
            helper.setText(message.text(), message.html());
        } catch (MessagingException | UnsupportedEncodingException ex) {
            throw new MailPreparationException("The mail could not be written", ex);
        }
        server.send(mail);
    }

    private static void report(MailProperties properties) {
        if (!properties.enabled()) {
            log.info("Mails are switched off");
        } else if (properties.testInbox()) {
            log.info("Mails go to the test inbox at {}:{} and to nobody else", properties.host(), properties.port());
        } else if (properties.allowedRecipients().isEmpty()) {
            log.warn("MAIL_ALLOWED_RECIPIENTS is empty, so {} sends no mail to anyone", properties.host());
        } else {
            log.info("Real mails go through {} to {} allowed address(es) only", properties.host(),
                    properties.allowedRecipients().size());
        }
    }
}
