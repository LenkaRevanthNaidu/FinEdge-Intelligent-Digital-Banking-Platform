package com.finedge.loan.domain;

import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, UUID> {

    List<LoanApplication> findByCustomerIdOrderBySubmittedAtDesc(UUID customerId);

    Page<LoanApplication> findByStatusOrderBySubmittedAt(LoanStatus status, Pageable pageable);

    boolean existsByCustomerIdAndStatus(UUID customerId, LoanStatus status);

    /** For decisions: a second officer waits here and then sees that the loan is already decided. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LoanApplication l where l.id = :id")
    Optional<LoanApplication> lock(UUID id);

    /** Two payments for one loan wait for each other, so an instalment is never collected twice. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from LoanApplication l where l.id = :id and l.customerId = :customerId")
    Optional<LoanApplication> lockOwn(UUID id, UUID customerId);

    @Query("""
            select distinct r.loan.id from LoanRepayment r
            where r.paidAt is null and r.dueDate <= :day""")
    List<UUID> findIdsWithUnpaidDueBy(LocalDate day);

    /** Null when there are none, as SQL's sum does. */
    @Query("""
            select sum(l.monthlyInstalment) from LoanApplication l
            where l.customerId = :customerId and l.status = LoanStatus.ACTIVE""")
    BigDecimal sumActiveInstalments(UUID customerId);
}
