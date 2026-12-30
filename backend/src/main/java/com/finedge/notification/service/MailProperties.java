package com.finedge.notification.service;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed view of finedge.mail.* in application.yml. Without settings every mail goes to Mailpit, a test
 * inbox on this computer. fraudAlertAddress is the bank's own inbox for suspicious transfers, empty for none.
 */
@Validated
@ConfigurationProperties("finedge.mail")
public record MailProperties(
        boolean enabled,
        String host,
        Integer port,
        String username,
        String password,
        @Email String fraudAlertAddress,
        @NotNull Duration maxAge) {

    /** Only the computer itself, or the container named mailpit. Neither passes a mail on. */
    private static final Set<String> TEST_INBOXES = Set.of("localhost", "127.0.0.1", "mailpit");

    public MailProperties {
        host = clean(host).isEmpty() ? "localhost" : clean(host).toLowerCase(Locale.ROOT);
        username = clean(username);
        fraudAlertAddress = clean(fraudAlertAddress);
        // Google shows an app password in groups of four, and copying can bring special spaces along.
        password = clean(password).replaceAll("[^\\x21-\\x7E]", "");
        if (port == null) {
            port = TEST_INBOXES.contains(host) ? 1025 : 587;
        }
        if (enabled && !TEST_INBOXES.contains(host) && (username.isEmpty() || password.isEmpty())) {
            throw new IllegalArgumentException("A real MAIL_HOST also needs MAIL_USERNAME and MAIL_PASSWORD.");
        }
    }

    public boolean testInbox() {
        return TEST_INBOXES.contains(host);
    }

    /** A record prints every field by default. This one holds a password. */
    @Override
    public String toString() {
        return "MailProperties[enabled=" + enabled + ", host=" + host + ", port=" + port + "]";
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }
}
