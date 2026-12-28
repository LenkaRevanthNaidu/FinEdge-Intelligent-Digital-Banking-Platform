package com.finedge.customer.api;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** What other modules may know about a customer. */
public interface CustomerDirectory {

    Optional<CustomerSummary> findByUserId(UUID userId);

    Optional<CustomerSummary> findById(UUID customerId);

    /** Names by customer id, read with one query for a whole list. */
    Map<UUID, String> fullNames(Collection<UUID> customerIds);

    record CustomerSummary(UUID id, UUID userId, String fullName, boolean kycVerified, UUID assignedEmployeeId) {

        public boolean isOwnedBy(UUID requesterId) {
            return userId.equals(requesterId);
        }

        public boolean isAssignedTo(UUID employeeId) {
            return employeeId.equals(assignedEmployeeId);
        }
    }
}
