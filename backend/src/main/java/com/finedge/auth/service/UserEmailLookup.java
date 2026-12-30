package com.finedge.auth.service;

import com.finedge.auth.api.UserEmails;
import com.finedge.auth.domain.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class UserEmailLookup implements UserEmails {

    private final UserRepository users;
    private final ConfirmedEmails confirmed;

    UserEmailLookup(UserRepository users, ConfirmedEmails confirmed) {
        this.users = users;
        this.confirmed = confirmed;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Address> addressOf(UUID userId) {
        return users.findById(userId).map(user -> new Address(user.getEmail(), confirmed.isConfirmed(user)));
    }
}
