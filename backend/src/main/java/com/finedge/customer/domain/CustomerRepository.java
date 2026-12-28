package com.finedge.customer.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CustomerRepository extends JpaRepository<Customer, UUID>, JpaSpecificationExecutor<Customer> {

    Optional<Customer> findByUserId(UUID userId);

    /** The customer themselves or the employee assigned to them. */
    @Query("select c from Customer c where c.id = :id and (c.userId = :userId or c.assignedEmployeeId = :userId)")
    Optional<Customer> findVisibleTo(UUID id, UUID userId);
}
