package com.finedge.auth.service;

import com.finedge.auth.api.AuthEvents;
import com.finedge.auth.api.AuthEvents.CustomerLoggedIn;
import com.finedge.auth.api.AuthEvents.StaffLoggedIn;
import com.finedge.auth.config.SecurityProperties;
import com.finedge.auth.domain.RefreshToken;
import com.finedge.auth.domain.RefreshTokenRepository;
import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.common.audit.AuditService;
import com.finedge.common.messaging.EventOutbox;
import com.finedge.customer.api.CustomerOnboarding;
import com.finedge.customer.api.CustomerOnboarding.NewCustomer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    public record RegisterCommand(String email, String password, String firstName, String lastName,
                                  String phone, LocalDate dateOfBirth) {
    }

    public record Session(String accessToken, String refreshToken, Instant refreshExpiresAt, UserView user) {
    }

    private final UserAccounts userAccounts;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final CustomerOnboarding customerOnboarding;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final AuditService audit;
    private final EventOutbox outbox;
    private final EmailConfirmationService emailConfirmations;
    private final SecurityProperties properties;
    private final Clock clock;
    private final String dummyHash;

    AuthService(UserAccounts userAccounts, UserRepository users, RefreshTokenRepository refreshTokens,
                CustomerOnboarding customerOnboarding, PasswordEncoder passwordEncoder, TokenService tokenService,
                AuditService audit, EventOutbox outbox, EmailConfirmationService emailConfirmations,
                SecurityProperties properties, Clock clock) {
        this.userAccounts = userAccounts;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.customerOnboarding = customerOnboarding;
        this.passwordEncoder = passwordEncoder;
        this.tokenService = tokenService;
        this.audit = audit;
        this.outbox = outbox;
        this.emailConfirmations = emailConfirmations;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Public sign-up always creates a CUSTOMER. The login, the profile and the audit record share one
     * transaction, so a failure in any of them leaves nothing behind.
     */
    @Transactional
    public UserView register(RegisterCommand command) {
        User user = userAccounts.create(command.email(), command.password(), RoleName.CUSTOMER);
        customerOnboarding.openProfile(new NewCustomer(user.getId(), command.firstName(), command.lastName(),
                command.phone(), command.dateOfBirth()));
        audit.record(user.getId(), "USER_REGISTERED", "USER", user.getId(), Map.of());
        emailConfirmations.sendFirstCode(user.getId());
        return UserView.from(user);
    }

    /** noRollbackFor: the failure counter and audit record must be saved although we throw. */
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public Session login(String email, String password) {
        Instant now = clock.instant();
        Optional<User> found = users.findByEmail(User.normalizeEmail(email));
        // Always run BCrypt, even for an unknown email, so response time does not reveal who has an account.
        boolean passwordMatches = passwordEncoder.matches(password, found.map(User::getPasswordHash).orElse(dummyHash));

        if (found.isEmpty()) {
            throw new InvalidCredentialsException();
        }
        User user = found.get();
        if (!user.isActive() || user.isLockedAt(now)) {
            audit.record(user.getId(), "LOGIN_BLOCKED", "USER", user.getId(), Map.of());
            throw new InvalidCredentialsException();
        }
        if (!passwordMatches) {
            users.recordFailedLogin(user.getId(), properties.maxFailedLogins(), now.plus(properties.lockDuration()));
            audit.record(user.getId(), "LOGIN_FAILED", "USER", user.getId(), Map.of());
            throw new InvalidCredentialsException();
        }
        if (user.hasFailedLogins()) {
            users.clearFailedLogins(user.getId());
        }
        audit.record(user.getId(), "LOGIN_SUCCEEDED", "USER", user.getId(), Map.of());
        if (user.roleNames().contains(RoleName.CUSTOMER)) {
            outbox.add(AuthEvents.TOPIC, user.getId(), new CustomerLoggedIn(user.getId()));
        } else {
            outbox.add(AuthEvents.TOPIC, user.getId(), new StaffLoggedIn(user.getId(),
                    user.roleNames().stream().map(Enum::name).sorted().toList()));
        }
        return issue(user, UUID.randomUUID(), now, now.plus(properties.refreshTokenTtl()));
    }

    /**
     * Rotation: each refresh token works once and is replaced. If a used token comes back, someone
     * has a copy, so every token from that login is revoked and both parties must log in again.
     */
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Session refresh(String rawToken) {
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findForUpdate(tokenService.hash(rawToken))
                .orElseThrow(InvalidRefreshTokenException::new);
        if (current.isRevoked()) {
            refreshTokens.revokeFamily(current.getFamilyId(), now);
            audit.record(current.getUserId(), "REFRESH_TOKEN_REUSED", "USER", current.getUserId(), Map.of());
            throw new InvalidRefreshTokenException();
        }
        User user = users.findById(current.getUserId()).orElseThrow(InvalidRefreshTokenException::new);
        if (current.isExpiredAt(now) || !user.isActive()) {
            throw new InvalidRefreshTokenException();
        }
        current.revoke(now);
        // The replacement keeps the original expiry, so one login can never last longer than 7 days.
        return issue(user, current.getFamilyId(), now, current.getExpiresAt());
    }

    /** Safe to repeat. The current access token still works until it expires (at most 10 minutes). */
    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findForUpdate(tokenService.hash(rawToken)).ifPresent(token -> {
            refreshTokens.revokeFamily(token.getFamilyId(), clock.instant());
            audit.record(token.getUserId(), "LOGGED_OUT", "USER", token.getUserId(), Map.of());
        });
    }

    private Session issue(User user, UUID familyId, Instant now, Instant refreshExpiresAt) {
        String refreshToken = tokenService.createRefreshToken();
        refreshTokens.save(new RefreshToken(user.getId(), familyId, tokenService.hash(refreshToken),
                now, refreshExpiresAt));
        return new Session(tokenService.createAccessToken(user), refreshToken, refreshExpiresAt, UserView.from(user));
    }
}
