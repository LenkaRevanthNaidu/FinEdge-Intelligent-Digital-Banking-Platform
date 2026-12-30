package com.finedge.auth.service;

import com.finedge.auth.domain.Role;
import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.RoleRepository;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import com.finedge.common.error.ApiException;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Creating a login is the same for customers, staff and the first admin, so it lives in one place. */
@Component
class UserAccounts {

    /** BCrypt reads at most 72 bytes. A longer password must be refused, not silently cut. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;

    UserAccounts(UserRepository users, RoleRepository roles, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
    }

    User create(String email, String rawPassword, RoleName role) {
        checkLength(rawPassword);
        if (users.existsByEmail(User.normalizeEmail(email))) {
            throw emailTaken();
        }
        Role assignedRole = roles.findByName(role)
                .orElseThrow(() -> new IllegalStateException("Role " + role + " is missing from the database"));
        try {
            return users.saveAndFlush(new User(email, passwordEncoder.encode(rawPassword), assignedRole));
        } catch (DataIntegrityViolationException ex) {
            // Two registrations passed the check above together. The unique constraint stopped the second.
            throw emailTaken();
        }
    }

    String hash(String rawPassword) {
        checkLength(rawPassword);
        return passwordEncoder.encode(rawPassword);
    }

    private static void checkLength(String rawPassword) {
        if (rawPassword.getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG",
                    "Password must be at most " + BCRYPT_MAX_BYTES + " bytes.");
        }
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_REGISTERED", "This email is already registered.");
    }
}
