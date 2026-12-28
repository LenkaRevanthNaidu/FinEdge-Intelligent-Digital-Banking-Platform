package com.finedge.customer.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface KycSubmissionRepository extends JpaRepository<KycSubmission, UUID> {

    List<KycSubmission> findByCustomerUserIdOrderBySubmittedAtDesc(UUID userId);

    /** @EntityGraph loads the customer in the same query, which avoids one extra query per row (N+1). */
    @EntityGraph(attributePaths = "customer")
    Page<KycSubmission> findByCustomerAssignedEmployeeIdAndStatus(UUID employeeId, KycSubmissionStatus status,
                                                                  Pageable pageable);

    Optional<KycSubmission> findByIdAndCustomerAssignedEmployeeId(UUID id, UUID employeeId);

    /** The customer who sent it or the employee assigned to that customer. Everyone else gets nothing. */
    @Query("""
            select s from KycSubmission s join s.customer c
            where s.id = :id and (c.userId = :userId or c.assignedEmployeeId = :userId)""")
    Optional<KycSubmission> findVisibleTo(UUID id, UUID userId);
}
