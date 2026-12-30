package com.finedge.transaction.service;

import com.finedge.auth.api.UserEmails;
import com.finedge.auth.api.UserEmails.Address;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.transaction.api.TransactionEvents;
import com.finedge.transaction.api.TransactionEvents.TransferCodeRequested;
import com.finedge.transaction.api.TransferCodes;
import com.finedge.transaction.domain.TransferOtp;
import com.finedge.transaction.domain.TransferOtpRepository;
import com.finedge.transaction.service.LedgerService.Movement;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * One-time codes for risky transfers. The sender's account must already be locked, so two parallel
 * guesses are counted one after the other. The code goes by mail to a confirmed address. Other customers
 * see it on the screen, which proves nothing and is only for the simulation.
 */
@Service
class TransferOtpService implements TransferCodes {

    private final TransferOtpRepository otps;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final UserEmails emails;
    private final EventOutbox outbox;
    private final boolean mailEnabled;
    private final TransactionProperties.Otp rules;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    TransferOtpService(TransferOtpRepository otps, PasswordEncoder encoder, AuditService audit,
                       UserEmails emails, EventOutbox outbox, @Value("${finedge.mail.enabled}") boolean mailEnabled,
                       TransactionProperties properties, Clock clock) {
        this.otps = otps;
        this.encoder = encoder;
        this.audit = audit;
        this.emails = emails;
        this.outbox = outbox;
        this.mailEnabled = mailEnabled;
        this.rules = properties.otp();
        this.clock = clock;
    }

    /** Why this transfer needs a code, or empty. beneficiaryAddedAt is null between a customer's own accounts. */
    Optional<String> reasonFor(BigDecimal amount, Instant beneficiaryAddedAt) {
        if (beneficiaryAddedAt == null) {
            return Optional.empty();
        }
        if (beneficiaryAddedAt.plus(rules.newBeneficiaryFor()).isAfter(clock.instant())) {
            return Optional.of("you added this beneficiary recently");
        }
        if (amount.compareTo(rules.largeAmount()) >= 0) {
            return Optional.of("the amount is large");
        }
        return Optional.empty();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public SentCode send(Movement movement, String toAccountNumber) {
        Instant now = clock.instant();
        // Without this limit, three guesses per code would be endless guesses.
        if (otps.countByFromAccountIdAndCreatedAtAfter(movement.fromAccountId(), now.minus(rules.maxCodesWindow()))
                >= rules.maxCodes()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_TOO_MANY",
                    "Too many codes were sent. Wait " + rules.maxCodesWindow().toMinutes() + " minutes and try again.");
        }
        Optional<String> address = emails.addressOf(movement.userId()).filter(Address::confirmed).map(Address::email)
                .filter(email -> mailEnabled);
        String code = address.isPresent() ? null : newCode();
        TransferOtp otp = otps.save(new TransferOtp(movement.userId(), movement.idempotencyKey(),
                movement.fromAccountId(), movement.toAccountId(), movement.amount(),
                code == null ? null : encoder.encode(code), now, now.plus(rules.validFor())));
        audit.record(movement.userId(), "TRANSFER_OTP_SENT", "TRANSFER_OTP", otp.getId(), Map.of());
        if (address.isPresent()) {
            outbox.add(TransactionEvents.TOPIC, movement.fromAccountId(), new TransferCodeRequested(movement.userId(),
                    otp.getId(), movement.amount(), toAccountNumber));
            return new SentCode(now.plus(rules.validFor()), null, address.get());
        }
        String sms = code + " is your FinEdge code to send Rs " + movement.amount().toPlainString()
                + " to account ending " + toAccountNumber.substring(toAccountNumber.length() - 4)
                + ". Never share it with anyone.";
        return new SentCode(now.plus(rules.validFor()), rules.showCode() ? sms : null, null);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> newCode(UUID otpId) {
        return otps.findById(otpId).filter(otp -> otp.isWaitingForItsMail(clock.instant())).map(otp -> {
            String code = newCode();
            otp.setCodeHash(encoder.encode(code));
            return code;
        });
    }

    private String newCode() {
        return "%06d".formatted(random.nextInt(1_000_000));
    }

    /** noRollbackFor: the failed attempt and its audit record must be saved although we throw. */
    @Transactional(propagation = Propagation.MANDATORY, noRollbackFor = WrongOtpException.class)
    public void use(Movement movement, String code) {
        Instant now = clock.instant();
        TransferOtp otp = otps.findFirstByUserIdAndIdempotencyKeyOrderByCreatedAtDesc(movement.userId(),
                        movement.idempotencyKey())
                .filter(sent -> sent.isUsable(now, rules.maxAttempts()))
                .filter(sent -> sent.isFor(movement.fromAccountId(), movement.toAccountId(), movement.amount()))
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "OTP_EXPIRED",
                        "There is no valid code for this transfer any more. Ask for a new one."));
        if (!encoder.matches(code, otp.getCodeHash())) {
            otp.addFailedAttempt();
            audit.record(movement.userId(), "TRANSFER_OTP_WRONG", "TRANSFER_OTP", otp.getId(), Map.of());
            throw new WrongOtpException(rules.maxAttempts() - otp.getFailedAttempts());
        }
        otp.markUsed(now);
    }
}
