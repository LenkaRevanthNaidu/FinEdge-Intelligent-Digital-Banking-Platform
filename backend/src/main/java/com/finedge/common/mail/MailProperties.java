package com.finedge.common.mail;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed view of finedge.mail.* in application.yml. Without settings every mail goes to Mailpit, a test
 * inbox on this computer. bankInbox gets the mails for the bank itself, empty for none.
 */
@Validated
@ConfigurationProperties("finedge.mail")
public record MailProperties(
        boolean enabled,
        String host,
        Integer port,
        String username,
        String password,
        @Email String bankInbox,
        @NotNull Duration maxAge) {

    /** Only the computer itself, or the container named mailpit. Neither passes a mail on. */
    private static final Set<String> TEST_INBOXES = Set.of("localhost", "127.0.0.1", "mailpit");

    private static final Pattern RESERVED = Pattern.compile(
            "[@.](example\\.(com|net|org)|example|test|invalid|localhost|local)$", Pattern.CASE_INSENSITIVE);

    public MailProperties {
        host = clean(host).isEmpty() ? "localhost" : clean(host).toLowerCase(Locale.ROOT);
        username = clean(username);
        bankInbox = clean(bankInbox);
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

    /** Domains that are reserved for examples and tests can never belong to a customer. */
    public boolean canReach(String email) {
        return testInbox() || !RESERVED.matcher(email).find();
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
