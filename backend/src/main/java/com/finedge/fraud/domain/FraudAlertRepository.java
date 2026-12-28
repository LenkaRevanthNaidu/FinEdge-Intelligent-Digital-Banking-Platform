package com.finedge.fraud.domain;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FraudAlertRepository extends JpaRepository<FraudAlert, UUID> {

    /** The most dangerous first, then the oldest. */
    @EntityGraph(attributePaths = "investigation")
    Page<FraudAlert> findByStatusOrderByRiskScoreDescCreatedAt(FraudAlertStatus status, Pageable pageable);
}
