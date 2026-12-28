package com.finedge.transaction.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BeneficiaryRepository extends JpaRepository<Beneficiary, UUID> {

    List<Beneficiary> findByCustomerIdOrderByNickname(UUID customerId);

    Optional<Beneficiary> findByIdAndCustomerId(UUID id, UUID customerId);

    boolean existsByCustomerIdAndAccountId(UUID customerId, UUID accountId);
}
