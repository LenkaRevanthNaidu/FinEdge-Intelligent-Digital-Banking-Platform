package com.finedge.auth.service;

import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserStatus;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** What the API may show about a user. The entity, with its password hash, never leaves the service. */
public record UserView(UUID id, String email, UserStatus status, Set<RoleName> roles, Instant createdAt) {

    static UserView from(User user) {
        return new UserView(user.getId(), user.getEmail(), user.getStatus(), user.roleNames(), user.getCreatedAt());
    }
}
