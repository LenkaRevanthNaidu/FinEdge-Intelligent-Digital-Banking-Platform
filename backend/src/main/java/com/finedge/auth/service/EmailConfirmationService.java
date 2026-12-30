package com.finedge.auth.service;

import com.finedge.auth.api.AuthEvents;
import com.finedge.auth.api.AuthEvents.EmailConfirmationRequested;
import com.finedge.auth.api.EmailCodes;
import com.finedge.auth.domain.EmailConfirmation;
import com.finedge.auth.domain.EmailConfirmationRepository;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves that an email address belongs to the user, before the bank sends anything else to it. The first
 * mail can reach a stranger, because anybody can type any address, so the number of codes is limited.
 */
@Service
public class EmailConfirmationService implements EmailCodes {

    public record Status(String email, boolean confirmed, boolean codeRequested) {
    }

    /** Its own class, so that the transaction can save the failed attempt although this is thrown. */
    static class WrongCodeException extends ApiException {

        WrongCodeException(int attemptsLeft) {
            super(HttpStatus.UNPROCESSABLE_ENTITY, "EMAIL_CODE_WRONG", attemptsLeft == 0
                    ? "Wrong code. Ask for a new one." : "Wrong code. Attempts left: " + attemptsLeft + ".");
        }
    }

    private static final Duration DAY = Duration.ofDays(1);

    private final UserRepository users;
    private final EmailConfirmationRepository confirmations;
    private final PasswordEncoder encoder;
    private final EventOutbox outbox;
    private final AuditService audit;
    private final EmailConfirmationProperties rules;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    EmailConfirmationService(UserRepository users, EmailConfirmationRepository confirmations, PasswordEncoder encoder,
                             EventOutbox outbox, AuditService audit, EmailConfirmationProperties rules, Clock clock) {
        this.users = users;
        this.confirmations = confirmations;
        this.encoder = encoder;
        this.outbox = outbox;
        this.audit = audit;
        this.rules = rules;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Status status(UUID userId) {
        User user = users.findById(userId).orElseThrow();
        boolean usable = newest(userId).filter(last -> last.isUsable(clock.instant(), rules.maxAttempts())
                || last.getCodeHash() == null).isPresent();
        return new Status(user.getEmail(), user.isEmailConfirmed(), usable);
    }

    /** At registration. A registration still works when today's limit for all is used up. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sendFirstCode(UUID userId) {
        if (!limitForAllReached(clock.instant())) {
            save(userId);
        }
    }

    @Transactional
    public Status requestCode(UUID userId) {
        Instant now = clock.instant();
        User user = lockUnconfirmed(userId);
        if (newest(userId).filter(last -> last.getRequestedAt().plus(rules.resendAfter()).isAfter(now)).isPresent()) {
            throw tooMany("A code was just sent. Wait a minute before you ask for another one.");
        }
        if (confirmations.countByUserIdAndRequestedAtAfter(userId, now.minus(DAY)) >= rules.maxPerDay()
                || limitForAllReached(now)) {
            throw tooMany("No more codes can be sent today. Try again tomorrow.");
        }
        save(userId);
        audit.record(userId, "EMAIL_CODE_REQUESTED", "USER", userId, Map.of());
        return new Status(user.getEmail(), false, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> newCode(UUID confirmationId) {
        return confirmations.findById(confirmationId)
                .filter(found -> users.findById(found.getUserId()).filter(user -> !user.isEmailConfirmed()).isPresent())
                .filter(found -> newest(found.getUserId()).filter(last -> last.getId().equals(confirmationId)).isPresent())
                .map(found -> {
                    String code = "%06d".formatted(random.nextInt(1_000_000));
                    found.setCode(encoder.encode(code), clock.instant().plus(rules.validFor()));
                    return code;
                });
    }

    /** noRollbackFor: the failed attempt must be saved although we throw. */
    @Transactional(noRollbackFor = WrongCodeException.class)
    public Status confirm(UUID userId, String code) {
        Instant now = clock.instant();
        User user = lockUnconfirmed(userId);
        EmailConfirmation last = newest(userId).filter(found -> found.isUsable(now, rules.maxAttempts()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EMAIL_CODE_EXPIRED",
                        "There is no valid code any more. Ask for a new one."));
        if (!encoder.matches(code, last.getCodeHash())) {
            last.addFailedAttempt();
            throw new WrongCodeException(rules.maxAttempts() - last.getFailedAttempts());
        }
        user.confirmEmail(now);
        audit.record(userId, "EMAIL_CONFIRMED", "USER", userId, Map.of());
        return new Status(user.getEmail(), true, false);
    }

    /** The lock makes parallel requests and parallel guesses wait for each other, so all are counted. */
    private User lockUnconfirmed(UUID userId) {
        User user = users.findForUpdate(userId).orElseThrow();
        if (user.isEmailConfirmed()) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_CONFIRMED", "Your email is already confirmed.");
        }
        return user;
    }

    private Optional<EmailConfirmation> newest(UUID userId) {
        return confirmations.findFirstByUserIdOrderByRequestedAtDesc(userId);
    }

    private void save(UUID userId) {
        EmailConfirmation confirmation = confirmations.save(new EmailConfirmation(userId, clock.instant()));
        outbox.add(AuthEvents.TOPIC, userId, new EmailConfirmationRequested(userId, confirmation.getId()));
    }

    private boolean limitForAllReached(Instant now) {
        return confirmations.countByRequestedAtAfter(now.minus(DAY)) >= rules.maxPerDayForAll();
    }

    private static ApiException tooMany(String message) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EMAIL_CODE_TOO_MANY", message);
    }
}
