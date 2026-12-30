package com.finedge.auth.service;

import com.finedge.auth.api.UserEmails;
import com.finedge.auth.domain.User;
import com.finedge.auth.domain.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class UserEmailLookup implements UserEmails {

    private final UserRepository users;

    UserEmailLookup(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> emailOf(UUID userId) {
        return users.findById(userId).map(User::getEmail);
    }
}
