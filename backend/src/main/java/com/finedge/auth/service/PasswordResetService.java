package com.finedge.auth.service;

import com.finedge.auth.api.AuthEvents;
import com.finedge.auth.api.AuthEvents.PasswordChanged;
import com.finedge.auth.api.AuthEvents.PasswordResetRequested;
import com.finedge.auth.api.PasswordResetLinks;
import com.finedge.auth.domain.PasswordReset;
import com.finedge.auth.domain.PasswordResetRepository;
import com.finedge.auth.domain.RefreshTokenRepository;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import com.finedge.common.messaging.EventOutbox;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** "Forgot password": a link by mail that works once and for a short time. */
@Service
public class PasswordResetService implements PasswordResetLinks {

    private final UserRepository users;
    private final PasswordResetRepository resets;
    private final RefreshTokenRepository refreshTokens;
    private final UserAccounts userAccounts;
    private final TokenService tokens;
    private final PasswordResetProperties rules;
    private final EventOutbox outbox;
    private final AuditService audit;
    private final Clock clock;

    PasswordResetService(UserRepository users, PasswordResetRepository resets, RefreshTokenRepository refreshTokens,
                         UserAccounts userAccounts, TokenService tokens, PasswordResetProperties rules,
                         EventOutbox outbox, AuditService audit, Clock clock) {
        this.users = users;
        this.resets = resets;
        this.refreshTokens = refreshTokens;
        this.userAccounts = userAccounts;
        this.tokens = tokens;
        this.rules = rules;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** Says nothing about the result, because the answer would tell a stranger who has an account here. */
    @Transactional
    public void request(String email) {
        Instant now = clock.instant();
        users.findByEmail(User.normalizeEmail(email)).flatMap(found -> users.findForUpdate(found.getId()))
                .filter(User::isActive)
                .filter(user -> resets.countByUserIdAndRequestedAtAfter(user.getId(), now.minus(Duration.ofHours(1)))
                        < rules.maxPerHour())
                .ifPresent(user -> {
                    PasswordReset reset = resets.save(new PasswordReset(user.getId(), now));
                    outbox.add(AuthEvents.TOPIC, user.getId(), new PasswordResetRequested(user.getId(), reset.getId()));
                    audit.record(user.getId(), "PASSWORD_RESET_REQUESTED", "USER", user.getId(), Map.of());
                });
    }

    /** The token stands behind a #. Browsers never send that part to a server, so it reaches no log file. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> newLink(UUID resetId) {
        return resets.findById(resetId).filter(reset -> reset.getUsedAt() == null).map(reset -> {
            String token = tokens.createRefreshToken();   // 256 random bits
            reset.setToken(tokens.hash(token), clock.instant().plus(rules.validFor()));
            return rules.websiteUrl().resolve("/reset-password") + "#token=" + token;
        });
    }

    @Transactional
    public void reset(String token, String newPassword) {
        Instant now = clock.instant();
        String newHash = userAccounts.hash(newPassword);   // first, so that a refused password does not use up the link
        PasswordReset reset = resets.findByTokenHash(tokens.hash(token)).filter(found -> found.isUsable(now))
                .orElseThrow(PasswordResetService::linkExpired);
        User user = users.findForUpdate(reset.getUserId()).filter(User::isActive)
                .orElseThrow(PasswordResetService::linkExpired);
        if (resets.use(reset.getId(), now) == 0) {
            throw linkExpired();
        }
        resets.endAllForUser(user.getId(), now);
        user.changePassword(newHash);
        // Whoever knew the old password must not stay logged in.
        refreshTokens.revokeAllForUser(user.getId(), now);
        audit.record(user.getId(), "PASSWORD_RESET", "USER", user.getId(), Map.of());
        outbox.add(AuthEvents.TOPIC, user.getId(), new PasswordChanged(user.getId()));
    }

    private static ApiException linkExpired() {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "RESET_LINK_EXPIRED",
                "This link was already used or is too old. Ask for a new one.");
    }
}
