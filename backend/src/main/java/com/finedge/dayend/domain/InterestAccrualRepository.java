package com.finedge.dayend.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface InterestAccrualRepository extends JpaRepository<InterestAccrual, Long> {

    boolean existsByBusinessDate(LocalDate day);

    @Query("select coalesce(sum(a.amount), 0) from InterestAccrual a where a.businessDate = :day")
    BigDecimal sumOf(LocalDate day);

    @Query("""
            select coalesce(sum(a.amount), 0) from InterestAccrual a
            where a.accountId = :accountId and a.businessDate <= :upTo and a.transactionId is null""")
    BigDecimal sumUnpaid(UUID accountId, LocalDate upTo);

    @Modifying(flushAutomatically = true)
    @Query("""
            update InterestAccrual a set a.transactionId = :transactionId
            where a.accountId = :accountId and a.businessDate <= :upTo and a.transactionId is null""")
    void markPaid(UUID accountId, LocalDate upTo, UUID transactionId);
}
