package com.finedge.auth.service;

import com.finedge.auth.domain.RefreshTokenRepository;
import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.auth.domain.UserStatus;
import com.finedge.common.audit.AuditService;
import com.finedge.common.error.ApiException;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdminService {

    private final UserAccounts userAccounts;
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final AuditService audit;
    private final Clock clock;

    UserAdminService(UserAccounts userAccounts, UserRepository users, RefreshTokenRepository refreshTokens,
                     AuditService audit, Clock clock) {
        this.userAccounts = userAccounts;
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<UserView> list(int page, int size) {
        Sort newestFirst = Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id"));
        return users.findAll(PageRequest.of(page, size, newestFirst)).map(UserView::from);
    }

    @Transactional
    public UserView createStaff(UUID adminId, String email, String password, RoleName role) {
        if (role == RoleName.CUSTOMER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_STAFF_ROLE", "Customers must register themselves.");
        }
        User user = userAccounts.create(email, password, role);
        audit.record(adminId, "STAFF_CREATED", "USER", user.getId(), Map.of("role", role.name()));
        return UserView.from(user);
    }

    @Transactional
    public UserView changeStatus(UUID adminId, UUID userId, UserStatus status) {
        if (adminId.equals(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "CANNOT_CHANGE_OWN_STATUS",
                    "Ask another administrator to change your status.");
        }
        User user = users.findById(userId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found."));
        user.changeStatus(status);
        if (status == UserStatus.DISABLED) {
            refreshTokens.revokeAllForUser(userId, clock.instant());
        }
        audit.record(adminId, "USER_STATUS_CHANGED", "USER", userId, Map.of("status", status.name()));
        return UserView.from(user);
    }

    /** Does nothing if the email exists, so restarts never reset the administrator's password. */
    @Transactional
    public void createFirstAdmin(String email, String password) {
        if (!users.existsByEmail(User.normalizeEmail(email))) {
            User admin = userAccounts.create(email, password, RoleName.ADMIN);
            audit.record(null, "ADMIN_BOOTSTRAPPED", "USER", admin.getId(), Map.of());
        }
    }
}
