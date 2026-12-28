package com.finedge.auth.service;

import com.finedge.auth.domain.RoleName;
import com.finedge.auth.domain.UserRepository;
import com.finedge.customer.api.StaffDirectory;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class UserStaffDirectory implements StaffDirectory {

    private final UserRepository users;

    UserStaffDirectory(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActiveBankEmployee(UUID userId) {
        return users.findById(userId)
                .filter(user -> user.isActive() && user.roleNames().contains(RoleName.BANK_EMPLOYEE))
                .isPresent();
    }
}
